import { readFile } from 'node:fs/promises';

import { expect, test, type Page } from '@playwright/test';

import { resetDemo, setClock, signIn } from '../support/app';
import { apiGet } from '../support/helpers';

// Tuesday 8 December 2026, 18:00 in Asia/Kolkata, so November is a complete month of history.
const NOW = '2026-12-08T12:30:00Z';

test.describe.configure({ mode: 'serial' });

test.beforeAll(async ({ request }) => {
  test.setTimeout(180_000);
  await resetDemo(request, NOW);
});

test.afterAll(async ({ request }) => {
  await setClock(request, null);
});

/** RFC 4180 parsing: quoted fields may hold commas, doubled quotes and line breaks. */
function parseCsv(text: string): string[][] {
  const rows: string[][] = [];
  let row: string[] = [];
  let field = '';
  let quoted = false;
  for (let i = 0; i < text.length; i++) {
    const char = text[i]!;
    if (quoted) {
      if (char === '"' && text[i + 1] === '"') {
        field += '"';
        i++;
      } else if (char === '"') quoted = false;
      else field += char;
    } else if (char === '"') quoted = true;
    else if (char === ',') {
      row.push(field);
      field = '';
    } else if (char === '\r' && text[i + 1] === '\n') {
      row.push(field);
      rows.push(row);
      row = [];
      field = '';
      i++;
    } else field += char;
  }
  if (field || row.length) rows.push([...row, field]);
  return rows;
}

async function openReport(page: Page, title: string, month?: string) {
  await page.goto('/reports');
  await page.getByRole('link', { name: new RegExp(title) }).click();
  await expect(page.getByRole('heading', { level: 1, name: title })).toBeVisible();
  if (month) {
    await page.getByRole('combobox', { name: 'Month' }).click();
    await page.getByRole('option', { name: month, exact: true }).click();
    await expect(page.getByText(new RegExp(`Period: 1 ${month.slice(0, 3)} .* ${month.slice(0, 3)} ${month.slice(-4)}`)).first()).toBeVisible();
  }
}

/** The preview's column headers and body rows, once it has finished loading. */
async function preview(page: Page, title: string) {
  const table = page.getByRole('region', { name: `${title} preview` });
  await expect(table.locator('[aria-busy="true"]')).toHaveCount(0);
  await expect(table.locator('tbody tr').first()).toBeVisible();
  const headers = (await table.getByRole('columnheader').allInnerTexts()).map((text) => text.trim());
  const rows = (await table.locator('tbody tr').allInnerTexts()).map((text) => text.replace(/\s+/g, ' ').trim());
  return { headers, rows };
}

async function downloadFile(page: Page, format: 'CSV' | 'PDF') {
  const [file] = await Promise.all([
    page.waitForEvent('download'),
    page.getByRole('button', { name: `Download ${format}` }).click(),
  ]);
  const path = await file.path();
  return { name: file.suggestedFilename(), bytes: await readFile(path) };
}

async function csvOf(page: Page) {
  const { name, bytes } = await downloadFile(page, 'CSV');
  expect(name).toMatch(/\.csv$/);
  expect([...bytes.subarray(0, 3)]).toEqual([0xef, 0xbb, 0xbf]);
  const [header, ...rows] = parseCsv(bytes.subarray(3).toString('utf8'));
  return { name, header: header!, rows };
}

async function expectPdf(page: Page) {
  const { name, bytes } = await downloadFile(page, 'PDF');
  expect(name).toMatch(/\.pdf$/);
  expect(bytes.subarray(0, 5).toString('latin1')).toBe('%PDF-');
  expect(bytes.length).toBeGreaterThan(1500);
}

test('[REQ-RPT-01] [REQ-RPT-12] [REQ-RPT-13] [REQ-RPT-11] an employee runs and exports their monthly attendance', async ({ page }) => {
  await signIn(page, 'employee');
  await page.goto('/reports');
  await expect(page.getByText('Reports cover your own records.')).toBeVisible();
  await openReport(page, 'Monthly attendance report', 'November 2026');
  const shown = await preview(page, 'Monthly attendance report');
  expect(shown.rows).toHaveLength(1);
  expect(shown.rows[0]).toContain('Aarav Patel');

  const csv = await csvOf(page);
  expect(csv.name).toContain('monthly-attendance');
  expect(csv.header).toEqual(shown.headers);
  expect(csv.rows).toHaveLength(shown.rows.length);
  expect(csv.rows[0]!.join(' ')).toContain('Aarav Patel');
  const api = await apiGet<{ rows: { totalItems: number } }>(page, '/api/reports/monthly-attendance?month=2026-11');
  expect(api.rows.totalItems).toBe(csv.rows.length);
  await expectPdf(page);
});

test('[REQ-RPT-05] [REQ-RPT-13] an employee exports their leave balances', async ({ page }) => {
  await signIn(page, 'employee');
  await openReport(page, 'Leave balance report');
  const shown = await preview(page, 'Leave balance report');
  const balances = await apiGet<unknown[]>(page, '/api/leave-balances/me?year=2026');
  expect(shown.rows).toHaveLength(balances.length);
  expect(shown.rows.join(' ')).toContain('Casual leave');

  const csv = await csvOf(page);
  expect(csv.header).toEqual(shown.headers);
  expect(csv.rows).toHaveLength(shown.rows.length);
  expect(csv.rows.map((row) => row.join(' ')).join(' ')).toContain('Earned leave');
  await expectPdf(page);

  await page.goto('/reports?type=department-summary');
  await expect(page.getByText('That report does not exist or is not available to you.')).toBeVisible();
});

test('[REQ-RPT-12] [REQ-RPT-13] a manager\'s reports cover the team; other departments are explained as unavailable', async ({ page }) => {
  await signIn(page, 'manager');
  await page.goto('/reports');
  await expect(page.getByText('Reports cover you and your direct reports.')).toBeVisible();
  await openReport(page, 'Monthly attendance report', 'November 2026');
  const shown = await preview(page, 'Monthly attendance report');
  const names = shown.rows.join(' ');
  expect(names).toContain('Priya Sharma');
  expect(names).toContain('Aarav Patel');
  expect(names).not.toContain('Neeraj Agarwal');
  const csv = await csvOf(page);
  expect(csv.header).toEqual(shown.headers);
  expect(csv.rows).toHaveLength(shown.rows.length);

  await openReport(page, 'Department attendance summary', 'November 2026');
  await page.getByRole('combobox', { name: 'Department' }).click();
  await page.getByRole('option', { name: 'Sales', exact: true }).click();
  await expect(page.getByText('Not available to you')).toBeVisible();
  await expect(page.getByText(/You do not have access to this report or to the selected employee or department\. Reports cover you and your direct reports\./)).toBeVisible();
});

test('[REQ-RPT-03] [REQ-RPT-13] HR runs the department summary for the whole organisation', async ({ page }) => {
  await signIn(page, 'hr');
  await page.goto('/reports');
  await expect(page.getByText('Reports cover the whole organisation.')).toBeVisible();
  await openReport(page, 'Department attendance summary', 'November 2026');
  const shown = await preview(page, 'Department attendance summary');
  const departments = await apiGet<{ name: string }[]>(page, '/api/departments');
  expect(shown.rows).toHaveLength(departments.length);
  for (const department of departments) expect(shown.rows.join(' ')).toContain(department.name);

  const csv = await csvOf(page);
  expect(csv.name).toContain('department-summary');
  expect(csv.header).toEqual(shown.headers);
  expect(csv.rows).toHaveLength(shown.rows.length);
  expect(csv.rows.map((row) => row[0])).toEqual(expect.arrayContaining(departments.map((d) => d.name)));
  await expectPdf(page);
});
