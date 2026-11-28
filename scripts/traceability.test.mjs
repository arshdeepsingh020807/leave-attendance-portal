import assert from 'node:assert/strict';
import { mkdirSync, mkdtempSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { dirname, join } from 'node:path';
import { after, describe, it } from 'node:test';

import { analyse, collectTestTags, findTags, main, parseRequirements } from './traceability.mjs';

const PLAN = `# Test plan

Mentions REQ-NOPE-01 in prose, which is not a requirement row.

| ID | Requirement |
|---|---|
| REQ-AUTH-01 | Sign in and sign out |
| REQ-LV-03 | Leave duration excludes weekends |
| REQ-UI-05 | Forms |
`;

function fixture(files) {
  const root = mkdtempSync(join(tmpdir(), 'traceability-'));
  for (const [path, content] of Object.entries(files)) {
    mkdirSync(dirname(join(root, path)), { recursive: true });
    writeFileSync(join(root, path), content);
  }
  return root;
}

const roots = [];
after(() => roots.forEach((root) => rmSync(root, { recursive: true, force: true })));

function project(files) {
  const root = fixture({ 'TEST_PLAN.md': PLAN, ...files });
  roots.push(root);
  return root;
}

function silently(fn) {
  const log = console.log;
  console.log = () => {};
  try {
    return fn();
  } finally {
    console.log = log;
  }
}

describe('parseRequirements', () => {
  it('reads only table rows, in order', () => {
    assert.deepEqual([...parseRequirements(PLAN).keys()], ['REQ-AUTH-01', 'REQ-LV-03', 'REQ-UI-05']);
    assert.equal(parseRequirements(PLAN).get('REQ-LV-03'), 'Leave duration excludes weekends');
  });
});

describe('findTags', () => {
  it('finds single, repeated, @Tags-wrapped and value= Java tags with line numbers', () => {
    const java = [
      '@Test',
      '@Tag("REQ-AUTH-01") @Tag("REQ-LV-03")',
      '@Tags({@Tag("REQ-UI-05"), @Tag( value = "REQ-LV-03" )})',
      '@Tag("slow")',
    ].join('\n');
    const pattern = /@Tag\(\s*(?:value\s*=\s*)?"(REQ-[A-Z0-9]+-\d+)"\s*\)/g;
    assert.deepEqual(findTags(java, pattern), [
      { id: 'REQ-AUTH-01', line: 2 },
      { id: 'REQ-LV-03', line: 2 },
      { id: 'REQ-UI-05', line: 3 },
      { id: 'REQ-LV-03', line: 3 },
    ]);
  });
});

describe('collectTestTags', () => {
  it('scans Java tags, Vitest and Playwright titles, and ignores other files', () => {
    const root = project({
      'backend/src/test/java/a/LeaveIT.java': 'class LeaveIT {\n  @Tag("REQ-LV-03")\n  void t() {}\n}\n',
      'backend/src/test/java/a/notes.txt': '@Tag("REQ-UI-05")\n',
      'frontend/src/Form.test.tsx': "it('[REQ-UI-05] disables submit', () => {});\n",
      'frontend/src/Form.tsx': "// '[REQ-AUTH-01]' in production code does not count\n",
      'frontend/tests/a11y.spec.ts': "test('[REQ-UI-05, REQ-AUTH-01] passes axe', () => {});\n",
      'e2e/node_modules/pkg/x.spec.ts': "test('[REQ-AUTH-01] vendored', () => {});\n",
      'e2e/notes.md': 'Covers [REQ-LV-03] manually.\n',
      'e2e/tests/login.spec.ts': "\ntest('[REQ-AUTH-01] signs in', () => {});\n",
    });
    const tags = collectTestTags(root);
    assert.deepEqual(Object.fromEntries(tags), {
      'REQ-LV-03': ['backend/src/test/java/a/LeaveIT.java:2'],
      'REQ-UI-05': ['frontend/src/Form.test.tsx:1', 'frontend/tests/a11y.spec.ts:1'],
      'REQ-AUTH-01': ['frontend/tests/a11y.spec.ts:1', 'e2e/tests/login.spec.ts:2'],
    });
  });
});

describe('analyse and main', () => {
  it('reports uncovered and unknown IDs', () => {
    const requirements = parseRequirements(PLAN);
    const tags = new Map([['REQ-AUTH-01', ['x:1']], ['REQ-ZZ-99', ['y:2']]]);
    assert.deepEqual(analyse(requirements, tags), { uncovered: ['REQ-LV-03', 'REQ-UI-05'], unknown: ['REQ-ZZ-99'] });
  });

  it('exits 0 in report mode and 1 in strict mode when coverage is incomplete', () => {
    const root = project({ 'e2e/a.spec.ts': "test('[REQ-AUTH-01] ok', () => {});\n" });
    assert.equal(silently(() => main(['--root', root])), 0);
    assert.equal(silently(() => main(['--root', root, '--strict'])), 1);
  });

  it('fails strict mode on an unknown ID even when everything is covered', () => {
    const all = "test('[REQ-AUTH-01, REQ-LV-03, REQ-UI-05] ok', () => {});\n";
    const complete = project({ 'e2e/a.spec.ts': all });
    assert.equal(silently(() => main(['--root', complete, '--strict'])), 0);
    const typo = project({ 'e2e/a.spec.ts': `${all}test('[REQ-AUTH-1] typo', () => {});\n` });
    assert.equal(silently(() => main(['--root', typo, '--strict'])), 1);
  });

  it('fails when TEST_PLAN.md has no requirement table', () => {
    const root = fixture({ 'TEST_PLAN.md': '# Empty\n' });
    roots.push(root);
    const error = console.error;
    console.error = () => {};
    try {
      assert.equal(main(['--root', root]), 1);
    } finally {
      console.error = error;
    }
  });
});
