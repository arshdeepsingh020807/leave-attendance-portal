import { defineConfig, devices } from '@playwright/test';

const port = process.env.E2E_PORT ?? '8090';
export const baseURL = process.env.E2E_BASE_URL ?? `http://localhost:${port}`;
export const demoPassword = process.env.DEMO_PASSWORD ?? 'E2e-Demo-Passphrase-2026';

/**
 * Runs the production jar (with the bundled single-page app) under the e2e profile against a PostgreSQL database
 * supplied through JDBC_DATABASE_URL. Specs reset the database to the demo organisation through /api/test/reset.
 */
export default defineConfig({
  testDir: './tests',
  fullyParallel: false,
  workers: 1,
  forbidOnly: !!process.env.CI,
  retries: process.env.CI ? 1 : 0,
  timeout: 60_000,
  expect: { timeout: 10_000 },
  reporter: process.env.CI ? [['list'], ['html', { open: 'never' }]] : 'list',
  use: {
    baseURL,
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
    timezoneId: 'Asia/Kolkata',
    locale: 'en-IN',
  },
  projects: [{ name: 'chromium', use: { ...devices['Desktop Chrome'] } }],
  webServer: process.env.E2E_BASE_URL
    ? undefined
    : {
        command: 'java -XX:TieredStopAtLevel=1 -Xmx512m -jar ../backend/target/leavedesk.jar',
        url: `${baseURL}/actuator/health/readiness`,
        reuseExistingServer: !process.env.CI,
        timeout: 180_000,
        stdout: 'ignore',
        stderr: 'pipe',
        env: {
          SPRING_PROFILES_ACTIVE: 'e2e',
          PORT: port,
          JDBC_DATABASE_URL: process.env.JDBC_DATABASE_URL ?? 'jdbc:postgresql://localhost:55432/leavedesk',
          JDBC_DATABASE_USERNAME: process.env.JDBC_DATABASE_USERNAME ?? 'leavedesk',
          JDBC_DATABASE_PASSWORD: process.env.JDBC_DATABASE_PASSWORD ?? 'leavedesk',
          DEMO_PASSWORD: demoPassword,
          COOKIE_SECURE: 'false',
          APP_BASE_URL: baseURL,
        },
      },
});
