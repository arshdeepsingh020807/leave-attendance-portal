#!/usr/bin/env node
// Requirement traceability: maps every requirement ID in TEST_PLAN.md to the tests that carry it.
// Java tests use @Tag("REQ-…"); Vitest and Playwright tests put "[REQ-…]" in the test title.
// Usage: node scripts/traceability.mjs [--strict] [--root <dir>]
// --strict exits 1 when a requirement has no test or a test names an unknown ID.

import { readdirSync, readFileSync, realpathSync } from 'node:fs';
import { join, relative, sep } from 'node:path';
import { fileURLToPath } from 'node:url';

const ID = 'REQ-[A-Z0-9]+-\\d+';
const REQUIREMENT_ROW = new RegExp(`^\\|\\s*(${ID})\\s*\\|\\s*(.*?)\\s*\\|\\s*$`, 'gm');
const JAVA_TAG = new RegExp(`@Tag\\(\\s*(?:value\\s*=\\s*)?"(${ID})"\\s*\\)`, 'g');
const TITLE_TAG = new RegExp(`\\[\\s*(${ID}(?:\\s*,\\s*${ID})*)\\s*\\]`, 'g');
const SKIPPED_DIRS = new Set(['node_modules', 'test-results', 'playwright-report', 'dist', 'coverage', 'target']);

const SOURCES = [
  { dir: 'backend/src/test/java', accepts: (f) => f.endsWith('.java'), pattern: JAVA_TAG },
  { dir: 'frontend/src', accepts: (f) => /\.test\.tsx?$/.test(f), pattern: TITLE_TAG },
  { dir: 'frontend/tests', accepts: isScript, pattern: TITLE_TAG },
  { dir: 'e2e', accepts: isScript, pattern: TITLE_TAG },
];

function isScript(file) {
  return /\.(?:[cm]?[jt]s|tsx|jsx)$/.test(file);
}

/** Returns Map(id → description) from the requirement table rows of TEST_PLAN.md. */
export function parseRequirements(markdown) {
  const requirements = new Map();
  for (const [, id, description] of markdown.matchAll(REQUIREMENT_ROW)) {
    requirements.set(id, description);
  }
  return requirements;
}

/** Returns [{ id, line }] for every requirement ID the pattern finds in a source file. */
export function findTags(source, pattern) {
  const found = [];
  for (const match of source.matchAll(pattern)) {
    const line = source.slice(0, match.index).split('\n').length;
    for (const id of match[1].split(',')) {
      found.push({ id: id.trim(), line });
    }
  }
  return found;
}

function* walk(dir) {
  let entries;
  try {
    entries = readdirSync(dir, { withFileTypes: true });
  } catch (error) {
    if (error.code === 'ENOENT') return;
    throw error;
  }
  for (const entry of entries.sort((a, b) => a.name.localeCompare(b.name))) {
    const path = join(dir, entry.name);
    if (entry.isDirectory()) {
      if (!SKIPPED_DIRS.has(entry.name)) yield* walk(path);
    } else if (entry.isFile()) {
      yield path;
    }
  }
}

/** Scans the test trees under root and returns Map(id → ["path:line", …]). */
export function collectTestTags(root) {
  const locations = new Map();
  for (const { dir, accepts, pattern } of SOURCES) {
    for (const file of walk(join(root, dir))) {
      if (!accepts(file)) continue;
      const where = relative(root, file).split(sep).join('/');
      for (const { id, line } of findTags(readFileSync(file, 'utf8'), pattern)) {
        if (!locations.has(id)) locations.set(id, []);
        locations.get(id).push(`${where}:${line}`);
      }
    }
  }
  return locations;
}

/** Compares requirements with test tags. */
export function analyse(requirements, locations) {
  const uncovered = [...requirements.keys()].filter((id) => !locations.has(id));
  const unknown = [...locations.keys()].filter((id) => !requirements.has(id)).sort();
  return { uncovered, unknown };
}

export function formatReport(requirements, locations, { uncovered, unknown }) {
  const lines = ['| Requirement | Tests | Locations |', '|---|---|---|'];
  for (const id of requirements.keys()) {
    const where = locations.get(id) ?? [];
    lines.push(`| ${id} | ${where.length} | ${where.join(', ') || '—'} |`);
  }
  const covered = requirements.size - uncovered.length;
  lines.push('', `Covered: ${covered}/${requirements.size} requirements.`);
  if (uncovered.length) lines.push(`Uncovered (${uncovered.length}): ${uncovered.join(', ')}`);
  for (const id of unknown) {
    lines.push(`Unknown ID ${id} used in: ${locations.get(id).join(', ')}`);
  }
  return lines.join('\n');
}

export function main(args) {
  const strict = args.includes('--strict');
  const rootIndex = args.indexOf('--root');
  const root = rootIndex >= 0 ? args[rootIndex + 1] : join(fileURLToPath(import.meta.url), '..', '..');
  const requirements = parseRequirements(readFileSync(join(root, 'TEST_PLAN.md'), 'utf8'));
  if (requirements.size === 0) {
    console.error('No requirement IDs found in TEST_PLAN.md.');
    return 1;
  }
  const locations = collectTestTags(root);
  const result = analyse(requirements, locations);
  console.log(formatReport(requirements, locations, result));
  return strict && (result.uncovered.length || result.unknown.length) ? 1 : 0;
}

if (process.argv[1] && fileURLToPath(import.meta.url) === realpathSync(process.argv[1])) {
  process.exitCode = main(process.argv.slice(2));
}
