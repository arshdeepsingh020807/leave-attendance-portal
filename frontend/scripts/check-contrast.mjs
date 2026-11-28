// Verifies WCAG 2.2 AA contrast for every text/background and UI/background token pair in both themes.
import { readFileSync } from 'node:fs';

const css = readFileSync(new URL('../src/styles/tokens.css', import.meta.url), 'utf8');

function block(selector) {
  const start = css.indexOf(`${selector} {`);
  if (start < 0) throw new Error(`Token block ${selector} not found`);
  const body = css.slice(start, css.indexOf('}', start));
  return Object.fromEntries([...body.matchAll(/--([\w-]+):\s*(#[0-9a-f]{6})\s*;/gi)].map((m) => [m[1], m[2]]));
}

const light = block(':root');
const themes = { light, dark: { ...light, ...block("[data-theme='dark']") } };

const TEXT = 4.5;
const UI = 3;
const surfaces = ['canvas', 'surface', 'subtle', 'hover'];
const statuses = ['pending', 'approved', 'rejected', 'cancelled', 'present', 'absent', 'late', 'leave', 'holiday', 'weekend'];
const tones = ['success', 'warning', 'danger', 'info'];

const pairs = [
  ...['text', 'text-muted', 'text-subtle', 'accent-text'].flatMap((fg) => surfaces.map((bg) => [fg, bg, TEXT])),
  // Tooltips use inverted colours.
  ['surface', 'text', TEXT],
  ['accent-fg', 'accent', TEXT],
  ['accent-fg', 'accent-hover', TEXT],
  ['accent-soft-text', 'accent-soft', TEXT],
  ['danger-fg', 'danger', TEXT],
  ['danger-fg', 'danger-hover', TEXT],
  ...tones.map((t) => [`${t}-text`, `${t}-soft`, TEXT]),
  ...tones.flatMap((t) => ['canvas', 'surface'].map((bg) => [`${t}-text`, bg, TEXT])),
  ...statuses.map((s) => [`status-${s}-fg`, `status-${s}-bg`, TEXT]),
  ...['border-strong', 'focus', 'accent', ...tones].flatMap((fg) => ['canvas', 'surface', 'subtle'].map((bg) => [fg, bg, UI])),
];

function luminance(hex) {
  const [r, g, b] = [1, 3, 5].map((i) => {
    const c = parseInt(hex.slice(i, i + 2), 16) / 255;
    return c <= 0.04045 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4;
  });
  return 0.2126 * r + 0.7152 * g + 0.0722 * b;
}

function ratio(a, b) {
  const [hi, lo] = [luminance(a), luminance(b)].sort((x, y) => y - x);
  return (hi + 0.05) / (lo + 0.05);
}

const failures = [];
let checked = 0;
for (const [theme, tokens] of Object.entries(themes)) {
  for (const [fg, bg, min] of pairs) {
    if (!tokens[fg] || !tokens[bg]) {
      failures.push(`${theme}: missing token --${tokens[fg] ? bg : fg}`);
      continue;
    }
    const value = ratio(tokens[fg], tokens[bg]);
    checked += 1;
    if (value < min) failures.push(`${theme}: --${fg} on --${bg} is ${value.toFixed(2)}:1, needs ${min}:1`);
  }
}

if (failures.length) {
  console.error(`Contrast check failed (${failures.length} of ${checked}):\n  ${failures.join('\n  ')}`);
  process.exit(1);
}
console.log(`Contrast check passed: ${checked} pairs meet WCAG 2.2 AA in light and dark themes.`);
