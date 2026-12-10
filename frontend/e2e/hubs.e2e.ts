import { expect, test } from '@playwright/test';
import { newUserLoggedIn, openHub } from './support';

// US-04 (PDP-20, PDP-34): see the hubs and the available e-bikes of a hub, by type
test.describe('Hubs and e-bikes', () => {
  test.beforeEach(async ({ page }) => {
    await newUserLoggedIn(page);
  });

  test('the hubs of the campus are listed', async ({ page }) => {
    const hubs = page.locator('#hub-list');
    for (const name of ['Residências', 'Biblioteca', 'Departamento de Informática']) {
      await expect(hubs.getByRole('link', { name, exact: true })).toBeVisible();
    }
  });

  test('a hub shows its available e-bikes grouped by type, without the ones charging', async ({
    page,
  }) => {
    await openHub(page, 'Residências');

    const eBikes = page.getByTestId('bike-group-E_BIKE');
    await expect(eBikes.getByRole('heading', { name: /^E-bikes \(\d+\)$/ })).toBeVisible();
    await expect(eBikes.getByRole('listitem').first()).toContainText(/battery \d+%/);
    await expect(page.getByTestId('bike-group-CARGO_E_BIKE')).toBeVisible();
    // PP-E003 starts at 12% (CHARGING) and the simulator, which charges it, is not running in these tests
    await expect(page.getByTestId('bike-PP-E003')).toHaveCount(0);
  });
});
