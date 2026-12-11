import { expect, test } from '@playwright/test';
import { localDateTime, newUserLoggedIn, openHub } from './support';

// US-05 (PDP-41, PDP-48): book an e-bike type at a hub for a period, see it in My activity, cancel it
test.describe('Book an e-bike', () => {
  test('a user books an e-bike for tomorrow, sees it confirmed and cancels it', async ({
    page,
  }) => {
    await newUserLoggedIn(page);
    await openHub(page, 'Residências');

    const start = new Date();
    start.setDate(start.getDate() + 1);
    start.setHours(10, 0, 0, 0);
    const end = new Date(start.getTime() + 60 * 60 * 1000);
    await page.locator('#book-start-E_BIKE').fill(localDateTime(start));
    await page.locator('#book-end-E_BIKE').fill(localDateTime(end));
    await page.locator('#book-submit-E_BIKE').click();

    await expect(page).toHaveURL(/\/activity$/);
    await expect(page.locator('#activity-message')).toHaveText('E-bike booked.');
    const upcoming = page.locator('#upcoming-bookings').getByRole('listitem');
    await expect(upcoming).toHaveCount(1);
    await expect(upcoming).toContainText('E-bike at Residências');
    await expect(upcoming.locator('[data-status]')).toHaveAttribute('data-status', 'CONFIRMED');

    // cancelling also frees the period again, so the test can run again on the same database
    await upcoming.getByRole('button', { name: /^Cancel the booking at Residências/ }).click();

    await expect(page.locator('#activity-message')).toHaveText('Booking cancelled.');
    await expect(page.locator('#upcoming-bookings')).toContainText(
      'You have no upcoming bookings.',
    );
    const past = page.locator('#past-bookings').getByRole('listitem');
    await expect(past.locator('[data-status]')).toHaveAttribute('data-status', 'CANCELLED');
  });

  test('a period whose end is before its start is refused before calling the API', async ({
    page,
  }) => {
    await newUserLoggedIn(page);
    await openHub(page, 'Residências');

    const start = new Date();
    start.setDate(start.getDate() + 1);
    start.setHours(11, 0, 0, 0);
    const end = new Date(start.getTime() - 60 * 60 * 1000);
    await page.locator('#book-start-E_BIKE').fill(localDateTime(start));
    await page.locator('#book-end-E_BIKE').fill(localDateTime(end));
    await page.locator('#book-submit-E_BIKE').click();

    await expect(page.locator('#book-error-E_BIKE')).toHaveText('The end must be after the start');
    await expect(page).toHaveURL(/\/hubs\/\d+$/);
  });
});
