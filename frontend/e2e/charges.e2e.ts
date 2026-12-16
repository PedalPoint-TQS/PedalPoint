import { expect, test } from '@playwright/test';
import { newUserLoggedIn, openHub, publishTelemetry } from './support';

const HUB = 'Residências';

// PDP-473: the charges of "My activity" (PDP-462). Unlocking an e-bike holds the deposit of the trip; ending the trip
// releases it (a trip within the maximum duration has no overtime).
test.describe('Charges of a user', () => {
  test('the deposit is held during the trip and released when it ends', async ({ page }) => {
    await newUserLoggedIn(page);

    // a new user has no charges yet
    await page.locator('#nav-activity').click();
    await expect(page.locator('#no-charges')).toBeVisible();

    // the first available e-bike of the hub, whatever earlier runs left there
    await openHub(page, HUB);
    const bike = page.getByTestId('bike-group-E_BIKE').getByRole('listitem').first();
    const code = (await bike.locator('strong').textContent())!.trim();
    const battery = Number(/battery (\d+)%/.exec((await bike.textContent()) ?? '')![1]);
    await page.getByRole('button', { name: `Unlock ${code}`, exact: true }).click();
    await expect(page.locator('#activity-message')).toHaveText(`Trip started on ${code}.`);

    // one charge: the deposit, held while the trip is on
    const charges = page.locator('#charge-table tbody tr');
    await expect(charges).toHaveCount(1);
    await expect(charges.first()).toContainText('Deposit');
    await expect(charges.first().locator('[data-status]')).toHaveAttribute('data-status', 'HELD');
    await expect(charges.first().locator('[data-status]')).toHaveText('Held');

    // the e-bike is locked back at the same hub, so the seed data stays as it was
    await publishTelemetry(code, { battery, hub: HUB, lock: 'LOCKED' });
    const endTrip = page.getByRole('button', { name: `End trip on ${code}`, exact: true });
    // the backend reads the telemetry asynchronously: until it has, ending the trip is refused, so try again
    await expect(async () => {
      await endTrip.click();
      await expect(page.locator('#activity-message')).toHaveText(`Trip ended at ${HUB}.`, {
        timeout: 2_000,
      });
    }).toPass({ timeout: 20_000 });

    // the same deposit, now released, and no overtime charge
    await expect(charges).toHaveCount(1);
    await expect(charges.first()).toContainText('Deposit');
    await expect(charges.first().locator('[data-status]')).toHaveAttribute(
      'data-status',
      'RELEASED',
    );
    await expect(charges.first().locator('[data-status]')).toHaveText('Released');
  });
});
