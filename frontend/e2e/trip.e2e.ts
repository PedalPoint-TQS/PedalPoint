import { expect, test } from '@playwright/test';
import { newUserLoggedIn, openHub, publishTelemetry } from './support';

const HUB = 'Departamento de Informática';

// US-06 and US-07 (PDP-38, PDP-48): unlock an e-bike at a hub, then end the trip with it locked at a hub
test.describe('Start and end a trip', () => {
  test('a user unlocks an e-bike, locks it at a hub and ends the trip', async ({ page }) => {
    await newUserLoggedIn(page);
    await openHub(page, HUB);

    // the first available e-bike of the hub, whatever earlier runs left there
    const bike = page.getByTestId('bike-group-E_BIKE').getByRole('listitem').first();
    const code = (await bike.locator('strong').textContent())!.trim();
    const battery = Number(/battery (\d+)%/.exec((await bike.textContent()) ?? '')![1]);
    await page.getByRole('button', { name: `Unlock ${code}`, exact: true }).click();

    await expect(page).toHaveURL(/\/activity$/);
    await expect(page.locator('#activity-message')).toHaveText(`Trip started on ${code}.`);
    await expect(page.locator('#active-trip-list')).toContainText(code);
    // the e-bike left the hub
    await openHub(page, HUB);
    await expect(page.getByTestId(`bike-${code}`)).toHaveCount(0);

    // the e-bike reports that it is locked back at the same hub, so the seed data stays as it was
    await publishTelemetry(code, { battery, hub: HUB, lock: 'LOCKED' });

    await page.locator('#nav-activity').click();
    const endTrip = page.getByRole('button', { name: `End trip on ${code}`, exact: true });
    // the backend reads the telemetry asynchronously: until it has, ending the trip is refused, so try again
    await expect(async () => {
      await endTrip.click();
      await expect(page.locator('#activity-message')).toHaveText(`Trip ended at ${HUB}.`, {
        timeout: 2_000,
      });
    }).toPass({ timeout: 20_000 });

    await expect(page.locator('#no-active-trip')).toBeVisible();
    await expect(page.locator('#past-trip-list')).toContainText(`${code}: ${HUB} → ${HUB}`);
    // the e-bike is back at the hub
    await openHub(page, HUB);
    await expect(page.getByTestId(`bike-${code}`)).toBeVisible();
  });
});
