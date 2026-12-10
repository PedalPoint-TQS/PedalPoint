import { defineConfig, devices } from '@playwright/test';

/**
 * End-to-end tests (PDP-59): the web UI in a real browser against the full stack of docker compose
 * (Nginx + backend + PostgreSQL + Mosquitto). Start the stack first, see the README ("End-to-end tests").
 * Files: e2e/*.e2e.ts (not *.test.ts, so Vitest does not pick them up).
 */
export default defineConfig({
  testDir: './e2e',
  testMatch: '**/*.e2e.ts',
  // one at a time: the tests share the e-bikes of the seed data
  workers: 1,
  fullyParallel: false,
  forbidOnly: !!process.env.CI,
  retries: process.env.CI ? 1 : 0,
  reporter: process.env.CI
    ? [
        ['list'],
        ['html', { open: 'never' }],
        ['junit', { outputFile: 'test-results/e2e-junit.xml' }],
      ]
    : [['list'], ['html', { open: 'never' }]],
  use: {
    // the Web UI of docker compose (FRONTEND_PORT, default 80)
    baseURL: process.env.E2E_BASE_URL ?? 'http://localhost',
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
  },
  projects: [{ name: 'chromium', use: { ...devices['Desktop Chrome'] } }],
});
