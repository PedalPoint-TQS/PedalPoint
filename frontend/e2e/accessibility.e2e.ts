import AxeBuilder from '@axe-core/playwright';
import { expect, test, type Page, type TestInfo } from '@playwright/test';
import { localDateTime, logIn, newUserLoggedIn, openHub } from './support';

// PDP-61: axe checks the pages against WCAG 2.1 A and AA. A serious or critical violation fails the test;
// every violation found (also minor and moderate) is attached to the report as axe-<page>.json.
const WCAG = ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'];

async function expectNoSeriousViolations(page: Page, testInfo: TestInfo, name: string) {
  const results = await new AxeBuilder({ page }).withTags(WCAG).analyze();
  await testInfo.attach(`axe-${name}.json`, {
    body: JSON.stringify(results.violations, null, 2),
    contentType: 'application/json',
  });
  const blocking = results.violations
    .filter((v) => v.impact === 'serious' || v.impact === 'critical')
    .map(
      (v) =>
        `${v.impact} ${v.id}: ${v.help} (${v.nodes.map((n) => n.target.join(' ')).join(', ')})`,
    );
  expect(blocking, `serious or critical accessibility violations on the ${name} page`).toEqual([]);
}

test.describe('Accessibility (axe)', () => {
  test('login page', async ({ page }, testInfo) => {
    await page.goto('/login');
    await expect(page.locator('#login-form')).toBeVisible();
    await expectNoSeriousViolations(page, testInfo, 'login');
  });

  test('register page, also with an error shown', async ({ page }, testInfo) => {
    await page.goto('/register');
    await expect(page.locator('#register-form')).toBeVisible();
    await expectNoSeriousViolations(page, testInfo, 'register');

    // the error message is part of the page too (role="alert")
    await page.locator('#register-submit').click();
    await expect(page.locator('#register-error')).toBeVisible();
    await expectNoSeriousViolations(page, testInfo, 'register-error');
  });

  test('hubs page and the page of a hub', async ({ page }, testInfo) => {
    await newUserLoggedIn(page);
    await expect(page.locator('#hub-list')).toBeVisible();
    await expectNoSeriousViolations(page, testInfo, 'hubs');

    await openHub(page, 'Residências');
    await expect(page.locator('#book-form-E_BIKE')).toBeVisible();
    await expectNoSeriousViolations(page, testInfo, 'hub');
  });

  test('my activity page, with a booking', async ({ page }, testInfo) => {
    await newUserLoggedIn(page);
    await openHub(page, 'Residências');
    const start = new Date();
    start.setDate(start.getDate() + 2);
    start.setHours(15, 0, 0, 0);
    await page.locator('#book-start-E_BIKE').fill(localDateTime(start));
    await page
      .locator('#book-end-E_BIKE')
      .fill(localDateTime(new Date(start.getTime() + 30 * 60 * 1000)));
    await page.locator('#book-submit-E_BIKE').click();
    await expect(page.locator('#activity-message')).toHaveText('E-bike booked.');
    await expect(page.locator('#upcoming-bookings').getByRole('listitem')).toHaveCount(1);

    await expectNoSeriousViolations(page, testInfo, 'activity');

    // leaves the period free again, so the tests can run again on the same database
    await page
      .locator('#upcoming-bookings')
      .getByRole('button', { name: /^Cancel the booking/ })
      .click();
    await expect(page.locator('#activity-message')).toHaveText('Booking cancelled.');
  });

  // PDP-461: needs the demo data (PDP-53), which creates demo-manager@ua.pt with the role CLIENT_MANAGER
  test('backoffice page of the university manager', async ({ page }, testInfo) => {
    const password = process.env.E2E_MANAGER_PASSWORD;
    test.skip(!password, 'needs the demo data: E2E_MANAGER_PASSWORD is the demo password');
    await page.goto('/login');
    await logIn(page, 'demo-manager@ua.pt', password);
    await expect(page).toHaveURL(/\/hubs$/);
    await page.locator('#nav-backoffice').click();
    await expect(page.locator('#rules-form')).toBeVisible();
    await expect(page.locator('#capacity-table')).toBeVisible();
    await expect(page.locator('#kpi-values')).toBeVisible();
    // the metrics or the message of their section, whatever the backend answers (PDP-465)
    await expect(page.locator('#metrics').locator('dl, [role="alert"]')).toBeVisible();

    await expectNoSeriousViolations(page, testInfo, 'backoffice');
  });
});
