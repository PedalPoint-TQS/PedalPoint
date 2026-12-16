// PDP-481: Lighthouse checks of the main pages of the web UI against the docker compose stack (the same stack as the
// E2E tests). Run from frontend/ with the stack up: npm run lighthouse. Reports: lighthouse-report/*.html.
//
// The Lighthouse Node API with puppeteer-core instead of Lighthouse CI: the session (JWT) lives in sessionStorage,
// which belongs to one tab, so the user logs in on the same page (tab) that Lighthouse then measures. Lighthouse still
// resets the storage before each page (cache included, so each page is measured as a first visit); that reset does not
// clear sessionStorage. Lighthouse's default (mobile) settings: a phone screen, slow 4G and a slower CPU.
import { chromium } from '@playwright/test';
import lighthouse from 'lighthouse';
import { mkdir, writeFile } from 'node:fs/promises';
import puppeteer from 'puppeteer-core';

const BASE_URL = (process.env.E2E_BASE_URL ?? 'http://localhost').replace(/\/$/, '');
const OUT_DIR = 'lighthouse-report';
const PASSWORD = 'lighthouse-password-1';
const CATEGORIES = ['accessibility', 'best-practices', 'performance'];
/** Below the minimum: an error (fails the job), or only a warning (CI machines are noisy). */
const THRESHOLDS = [
  { category: 'accessibility', min: 0.9, failBelow: true },
  { category: 'best-practices', min: 0.9, failBelow: true },
  { category: 'performance', min: 0.8, failBelow: false },
];

const browser = await puppeteer.launch({
  // the Chromium of Playwright, already installed for the E2E tests; CHROME_PATH to use another one
  executablePath: process.env.CHROME_PATH ?? chromium.executablePath(),
  headless: true,
  // the Ubuntu runners do not allow the Chrome sandbox (no unprivileged user namespaces); Playwright does the same
  args: process.env.CI ? ['--no-sandbox'] : [],
});

const results = [];
try {
  const page = await browser.newPage();
  // public page, measured before the login
  results.push(await audit(page, 'login', '/login'));
  await logInAsNewUser(page);
  results.push(await audit(page, 'hubs', '/hubs'));
  results.push(await audit(page, 'activity', '/activity'));
} finally {
  await browser.close();
}

let failed = false;
const lines = ['| Page | Accessibility | Best practices | Performance |', '|---|---|---|---|'];
for (const { name, scores } of results) {
  lines.push(`| ${name} | ${CATEGORIES.map((c) => format(scores[c])).join(' | ')} |`);
  for (const { category, min, failBelow } of THRESHOLDS) {
    const score = scores[category];
    if (score !== null && score >= min) continue;
    const text = `Lighthouse ${category} of the ${name} page is ${format(score)}, below ${min}`;
    if (failBelow) failed = true;
    console.log(`::${failBelow ? 'error' : 'warning'}::${text}`);
  }
}
const summary = `## Lighthouse (mobile)\n\n${lines.join('\n')}\n`;
await writeFile(`${OUT_DIR}/summary.md`, summary);
console.log(summary);
console.log(`Reports in ${OUT_DIR}/`);
process.exitCode = failed ? 1 : 0;

/** Registers a new @ua.pt user and logs in on this page, as the E2E tests do; ends on the hubs page. */
async function logInAsNewUser(page) {
  const email = `lighthouse-${Date.now()}-${Math.floor(Math.random() * 1_000_000)}@ua.pt`;
  await page.goto(`${BASE_URL}/register`);
  await page.locator('#register-email').fill(email);
  await page.locator('#register-password').fill(PASSWORD);
  await page.select('#register-profile', 'STUDENT');
  await page.locator('#register-submit').click();
  await page.locator('#register-success').wait();
  await page.locator('#login-email').fill(email);
  await page.locator('#login-password').fill(PASSWORD);
  await page.locator('#login-submit').click();
  await page.waitForFunction(() => location.pathname === '/hubs');
}

/** Runs Lighthouse on the page at this path and saves its HTML report. */
async function audit(page, name, path) {
  const url = `${BASE_URL}${path}`;
  const result = await lighthouse(
    url,
    {
      output: 'html',
      onlyCategories: CATEGORIES,
      logLevel: 'error',
    },
    undefined,
    page,
  );
  if (!result) throw new Error(`Lighthouse returned no result for ${url}`);
  const { lhr, report } = result;
  if (lhr.runtimeError)
    throw new Error(`Lighthouse could not load ${url}: ${lhr.runtimeError.message}`);
  // a lost session sends the page to the login: do not report the login page under another name
  const finalPath = new URL(lhr.finalDisplayedUrl).pathname;
  if (finalPath !== path) throw new Error(`${url} ended on ${finalPath}: not logged in`);
  await mkdir(OUT_DIR, { recursive: true });
  await writeFile(`${OUT_DIR}/${name}.html`, report);
  const scores = Object.fromEntries(CATEGORIES.map((c) => [c, lhr.categories[c]?.score ?? null]));
  return { name, scores };
}

function format(score) {
  return score === null || score === undefined ? 'n/a' : score.toFixed(2);
}
