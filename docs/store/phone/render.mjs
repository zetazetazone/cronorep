// Renders the phone store screenshots (Google Play) from screens.html.
// The raw screenshots in raw/ come from capture.ps1.
// Usage: NODE_PATH=cook/harness/node_modules node docs/store/phone/render.mjs
// Output: docs/store/assets/phone-<n>-<name>.png at 1080x1920.
import { createRequire } from 'node:module';
import { fileURLToPath, pathToFileURL } from 'node:url';
import path from 'node:path';

const require = createRequire(import.meta.url);
const { chromium } = require('playwright');

const here = path.dirname(fileURLToPath(import.meta.url));
const src = pathToFileURL(path.join(here, 'screens.html')).href;
const out = path.join(here, '..', 'assets');
// The same order as the list in screens.html.
const names = ['rest', 'go', 'stats', 'plan', 'export', 'settings'];
// Optional: pass shot numbers to render only those, e.g. `render.mjs 4 5`.
const only = process.argv.slice(2).map(Number);

const browser = await chromium.launch();
const page = await browser.newPage({ viewport: { width: 1080, height: 1920 }, deviceScaleFactor: 1 });
for (let i = 0; i < names.length; i++) {
  if (only.length && !only.includes(i + 1)) continue;
  await page.goto(`${src}?s=${i + 1}`, { waitUntil: 'networkidle' });
  await page.evaluate(() => document.fonts.ready);
  const file = path.join(out, `phone-${i + 1}-${names[i]}.png`);
  await page.screenshot({ path: file, omitBackground: false });
  console.log('wrote', file);
}
await browser.close();
