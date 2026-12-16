import { expect, test, type Page } from '@playwright/test';
import { DEMO_PASSWORD, localDateTime, logInAsDemo, newUserLoggedIn } from './support';

const MANAGER = 'demo-manager@ua.pt';
const HUB = 'Residências';
const RULE = '#rule-maxBookingAdvanceDays';

async function openBackoffice(page: Page) {
  await page.locator('#nav-backoffice').click();
  await expect(page.locator('#backoffice-heading')).toHaveText('Backoffice');
}

/** The capacity field of a hub, found by its label (the hub name). */
function capacityOf(page: Page, hub: string) {
  return page.locator('#capacity-table').getByLabel(hub, { exact: true });
}

async function saveCapacity(page: Page, hub: string, capacity: string) {
  await capacityOf(page, hub).fill(capacity);
  await page.getByRole('button', { name: `Save the capacity of ${hub}`, exact: true }).click();
}

// PDP-473: the backoffice of the university manager (PDP-461) with demo-manager@ua.pt (PDP-53). Every change is
// undone at the end of its test, so the other tests and later runs find the seed values.
test.describe('Backoffice of the university manager', () => {
  test.skip(!DEMO_PASSWORD, 'needs the demo data: E2E_MANAGER_PASSWORD is the demo password');

  test.beforeEach(async ({ page }) => {
    await logInAsDemo(page, MANAGER);
    await openBackoffice(page);
  });

  test('changes a rule of use, which is kept after a reload', async ({ page }) => {
    const field = page.locator(RULE);
    await expect(field).not.toHaveValue('');
    const original = await field.inputValue();
    const changed = String(Number(original) + 1);
    try {
      await field.fill(changed);
      await page.locator('#rules-submit').click();
      await expect(page.locator('#rules-message')).toHaveText(
        'Rules saved. They apply to new bookings and trips.',
      );

      await page.reload();
      await expect(page.locator(RULE)).toHaveValue(changed);
    } finally {
      await page.locator(RULE).fill(original);
      await page.locator('#rules-submit').click();
      await expect(page.locator('#rules-message')).toBeVisible();
    }
    await expect(page.locator(RULE)).toHaveValue(original);
  });

  test('refuses a rule that is not a whole number', async ({ page }) => {
    await page.locator(RULE).fill('');
    await page.locator('#rules-submit').click();
    await expect(page.locator('#rules-error')).toHaveText('Enter a whole number for every rule');
    await expect(page.locator('#rules-message')).toHaveCount(0);
  });

  test('changes the capacity of a hub, which is kept after a reload', async ({ page }) => {
    const field = capacityOf(page, HUB);
    await expect(field).not.toHaveValue('');
    const original = await field.inputValue();
    const changed = String(Number(original) + 5);
    try {
      await saveCapacity(page, HUB, changed);
      await expect(page.locator('#capacity-message')).toHaveText(
        `${HUB} now has ${changed} docks.`,
      );

      await page.reload();
      await expect(capacityOf(page, HUB)).toHaveValue(changed);
    } finally {
      await saveCapacity(page, HUB, original);
      await expect(page.locator('#capacity-message')).toHaveText(
        `${HUB} now has ${original} docks.`,
      );
    }
  });

  test('refuses a capacity smaller than the e-bikes of the hub', async ({ page }) => {
    const original = await capacityOf(page, HUB).inputValue();
    // the hub has e-bikes of the seed data, so one dock is not enough (409 of PDP-477)
    await saveCapacity(page, HUB, '1');
    await expect(page.locator('#capacity-error')).toHaveText(
      new RegExp(`^${HUB}: The hub has \\d+ e-bikes$`),
    );

    // the capacity did not change
    await page.reload();
    await expect(capacityOf(page, HUB)).toHaveValue(original);
  });

  test('shows the KPIs of a period and refuses a period that ends before it starts', async ({
    page,
  }) => {
    // the default period: the last 7 days
    await expect(page.locator('#kpi-values')).toBeVisible();
    for (const kpi of ['kpi-utilization', 'kpi-availability', 'kpi-mttr']) {
      await expect(page.getByTestId(kpi)).not.toBeEmpty();
    }

    const today = localDateTime(new Date()).slice(0, 10);
    const yesterday = localDateTime(new Date(Date.now() - 24 * 60 * 60 * 1000)).slice(0, 10);
    await page.locator('#kpi-from').fill(today);
    await page.locator('#kpi-to').fill(yesterday);
    await page.locator('#kpi-submit').click();
    await expect(page.locator('#kpi-error')).toBeVisible();
    await expect(page.locator('#kpi-values')).toHaveCount(0);

    await page.locator('#kpi-from').fill(yesterday);
    await page.locator('#kpi-to').fill(today);
    await page.locator('#kpi-submit').click();
    await expect(page.locator('#kpi-values')).toBeVisible();
  });
});

test('a user without the role does not see the backoffice', async ({ page }) => {
  await newUserLoggedIn(page);
  await expect(page.locator('#nav-backoffice')).toHaveCount(0);
  await page.goto('/backoffice');
  await expect(page.locator('#no-access')).toHaveText('You do not have access to this page');
});
