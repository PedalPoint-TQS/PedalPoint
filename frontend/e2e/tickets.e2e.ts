import { expect, test, type Page } from '@playwright/test';
import { DEMO_PASSWORD, logInAsDemo, newUserLoggedIn } from './support';

const OPERATOR = 'demo-operator@ua.pt';
const TECHNICIAN = 'demo-technician@ua.pt';
const HUB = 'Biblioteca';

/** A new e-bike code for each run (at most 20 characters), so the test can run again on the same database. */
function newCode(): string {
  return `E2E-${Date.now().toString(36).toUpperCase()}`;
}

/** The state of an e-bike in the fleet table of the operator page. */
function fleetState(page: Page, code: string) {
  return page.getByTestId(`fleet-state-${code}`);
}

// PDP-473: the operator page (PDP-51, PDP-468) and the technician page (PDP-468), with the demo accounts (PDP-53).
// The operator registers a new e-bike, opens a ticket for it and assigns it to the technician; the technician closes
// it; the operator then retires the e-bike, so it does not stay in the fleet of later runs.
test.describe('Maintenance tickets', () => {
  test.skip(!DEMO_PASSWORD, 'needs the demo data: E2E_MANAGER_PASSWORD is the demo password');

  test('an operator opens and assigns a ticket, the technician closes it', async ({ browser }) => {
    const code = newCode();
    // two browsers side by side, each with its own login
    const operatorContext = await browser.newContext();
    const technicianContext = await browser.newContext();
    const operator = await operatorContext.newPage();
    const technician = await technicianContext.newPage();

    // the operator registers the e-bike at a hub
    await logInAsDemo(operator, OPERATOR);
    await operator.locator('#nav-fleet').click();
    await expect(operator.locator('#operator-heading')).toHaveText('Fleet');
    await operator.locator('#register-code').fill(code);
    await operator.locator('#register-type').selectOption('E_BIKE');
    await operator.locator('#register-battery').fill('80');
    await operator.locator('#register-hub').selectOption({ label: HUB });
    await operator.locator('#register-submit').click();
    await expect(operator.locator('#fleet-message')).toHaveText(`${code} registered at ${HUB}.`);
    await expect(fleetState(operator, code)).toHaveAttribute('data-state', 'AVAILABLE');

    // opens a ticket for it: the e-bike goes to maintenance
    await operator.locator('#ticket-code').fill(code);
    await operator.locator('#ticket-type').selectOption('REPAIR');
    await operator.locator('#ticket-severity').selectOption('CRITICAL');
    await operator.locator('#ticket-description').fill('Brake cable broken (E2E test)');
    await operator.locator('#open-ticket-submit').click();
    const opened = operator.locator('#fleet-message');
    await expect(opened).toHaveText(new RegExp(`^Ticket \\d+ opened for ${code}\\.$`));
    const ticketId = /^Ticket (\d+)/.exec((await opened.textContent()) ?? '')![1];
    await expect(fleetState(operator, code)).toHaveAttribute('data-state', 'MAINTENANCE');
    await expect(operator.getByTestId(`ticket-${ticketId}`)).toContainText(code);

    // assigns it to the technician
    await operator.locator(`#assign-email-${ticketId}`).fill(TECHNICIAN);
    await operator.locator(`#assign-submit-${ticketId}`).click();
    await expect(operator.locator('#fleet-message')).toHaveText(
      `Ticket ${ticketId} (${code}) assigned to ${TECHNICIAN}.`,
    );
    await expect(operator.getByTestId(`ticket-technician-${ticketId}`)).toHaveText(TECHNICIAN);

    // the technician sees the ticket in "My tickets" and closes it
    await logInAsDemo(technician, TECHNICIAN);
    await technician.locator('#nav-tickets').click();
    await expect(technician.locator('#technician-heading')).toHaveText('My tickets');
    const row = technician.getByTestId(`my-ticket-${ticketId}`);
    await expect(row).toContainText(code);
    await expect(row).toContainText(HUB);
    await expect(row).toContainText('Critical');
    await technician.locator(`#close-ticket-${ticketId}`).click();
    await expect(technician.locator('#tickets-message')).toHaveText(
      `Ticket ${ticketId} (${code}) closed.`,
    );
    await expect(row).toHaveCount(0);

    // the ticket is no longer open and the e-bike is back in service
    await operator.reload();
    await expect(operator.getByTestId(`ticket-${ticketId}`)).toHaveCount(0);
    await expect(fleetState(operator, code)).toHaveAttribute('data-state', 'AVAILABLE');

    // retires the e-bike, so later runs do not find it in the hub
    await operator.locator(`#retire-${code}`).click();
    await expect(operator.locator('#fleet-message')).toHaveText(`${code} retired.`);
    await expect(fleetState(operator, code)).toHaveAttribute('data-state', 'RETIRED');

    await operatorContext.close();
    await technicianContext.close();
  });
});

test('a user without the role sees neither page', async ({ page }) => {
  await newUserLoggedIn(page);
  await expect(page.locator('#nav-fleet')).toHaveCount(0);
  await expect(page.locator('#nav-tickets')).toHaveCount(0);
  for (const path of ['/operator', '/technician']) {
    await page.goto(path);
    await expect(page.locator('#no-access')).toHaveText('You do not have access to this page');
  }
});
