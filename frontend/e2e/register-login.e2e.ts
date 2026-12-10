import { expect, test } from '@playwright/test';
import { logIn, newEmail, register } from './support';

// US-01 (PDP-19, PDP-47): register with a @ua.pt email and log in
test.describe('Register and log in', () => {
  test('a new user registers, logs in, sees the hubs and logs out', async ({ page }) => {
    const email = newEmail();

    await register(page, email);
    await expect(page.locator('#register-success')).toHaveText(
      'Account created. You can log in now.',
    );

    await logIn(page, email);
    await expect(page).toHaveURL(/\/hubs$/);
    await expect(page.locator('#hubs-heading')).toHaveText('Hubs');

    await page.locator('#logout-button').click();
    await expect(page).toHaveURL(/\/login$/);
    // the token is gone: a page that needs login goes back to the login page
    await page.goto('/activity');
    await expect(page).toHaveURL(/\/login$/);
  });

  test('a wrong password is rejected and the user stays on the login page', async ({ page }) => {
    const email = newEmail();
    await register(page, email);

    await logIn(page, email, 'not-the-password');

    await expect(page.locator('#login-error')).toHaveText('Invalid email or password');
    await expect(page).toHaveURL(/\/login$/);
  });

  test('an email outside @ua.pt cannot register', async ({ page }) => {
    await page.goto('/register');
    await page.locator('#register-email').fill(`e2e-${Date.now()}@gmail.com`);
    await page.locator('#register-password').fill('e2e-password-1');
    await page.locator('#register-profile').selectOption('STUDENT');
    await page.locator('#register-submit').click();

    await expect(page.locator('#register-error')).toBeVisible();
    await expect(page).toHaveURL(/\/register$/);
  });
});
