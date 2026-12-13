import axe from 'axe-core';

// PDP-468: axe on the rendered page, against WCAG 2.1 A and AA (the same tags as e2e/accessibility.e2e.ts).
// jsdom has no layout, so color-contrast is left to the Playwright check.
const WCAG = ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'];

/** Every axe violation on the page, as "impact rule: help (elements)"; [] when there is none. */
export async function axeViolations(root: Element = document.body): Promise<string[]> {
  const results = await axe.run(root, {
    runOnly: { type: 'tag', values: WCAG },
    rules: { 'color-contrast': { enabled: false } },
  });
  return results.violations.map(
    (v) => `${v.impact} ${v.id}: ${v.help} (${v.nodes.map((n) => n.target.join(' ')).join(', ')})`,
  );
}
