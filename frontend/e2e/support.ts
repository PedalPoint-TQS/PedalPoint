import { expect, type Page } from '@playwright/test';
import mqtt from 'mqtt';

export const PASSWORD = 'e2e-password-1';

/** A new @ua.pt address for each test, so the tests can run again on the same database. */
export function newEmail(): string {
  return `e2e-${Date.now()}-${Math.floor(Math.random() * 1_000_000)}@ua.pt`;
}

/** Registers through the register page; ends on the login page with the success message. */
export async function register(page: Page, email: string, password = PASSWORD) {
  await page.goto('/register');
  await page.locator('#register-email').fill(email);
  await page.locator('#register-password').fill(password);
  await page.locator('#register-profile').selectOption('STUDENT');
  await page.locator('#register-submit').click();
  await expect(page).toHaveURL(/\/login$/);
  await expect(page.locator('#register-success')).toBeVisible();
}

/** Logs in through the login page (the current page must be the login page). */
export async function logIn(page: Page, email: string, password = PASSWORD) {
  await page.locator('#login-email').fill(email);
  await page.locator('#login-password').fill(password);
  await page.locator('#login-submit').click();
}

/** A new user, registered and logged in; ends on the hubs page. */
export async function newUserLoggedIn(page: Page): Promise<string> {
  const email = newEmail();
  await register(page, email);
  await logIn(page, email);
  await expect(page).toHaveURL(/\/hubs$/);
  return email;
}

/** Opens a hub from the hubs page by its name. */
export async function openHub(page: Page, name: string) {
  await page.locator('#nav-hubs').click();
  await page.locator('#hub-list').getByRole('link', { name, exact: true }).click();
  await expect(page.locator('#hub-heading')).toHaveText(name);
}

/**
 * Sends the telemetry of an e-bike to the broker of docker compose, as the e-bike itself would
 * (topic pedalpoint/bikes/<code>/telemetry, read by the backend).
 */
export async function publishTelemetry(
  code: string,
  reading: { battery: number; hub: string; lock: string },
) {
  const url = process.env.E2E_MQTT_URL ?? 'mqtt://localhost:1883';
  const client = await mqtt.connectAsync(url);
  try {
    await client.publishAsync(
      `pedalpoint/bikes/${code}/telemetry`,
      JSON.stringify({ ...reading, faultCode: null }),
      {
        qos: 1,
      },
    );
  } finally {
    await client.endAsync();
  }
}

/** "YYYY-MM-DDTHH:mm" for an <input type="datetime-local">, in the browser's local time. */
export function localDateTime(date: Date): string {
  const pad = (n: number) => String(n).padStart(2, '0');
  return (
    `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}` +
    `T${pad(date.getHours())}:${pad(date.getMinutes())}`
  );
}

/**
 * The password of the demo accounts (PDP-53: demo-operator@ua.pt, demo-technician@ua.pt, demo-manager@ua.pt): the E2E
 * workflow passes the demo password as E2E_MANAGER_PASSWORD. Undefined when the stack runs without the demo data, so
 * the tests that need those accounts are skipped.
 */
export const DEMO_PASSWORD = process.env.E2E_MANAGER_PASSWORD;

/** Logs in with a demo account (from any page); ends on the hubs page. */
export async function logInAsDemo(page: Page, email: string) {
  await page.goto('/login');
  await logIn(page, email, DEMO_PASSWORD);
  await expect(page).toHaveURL(/\/hubs$/);
}
