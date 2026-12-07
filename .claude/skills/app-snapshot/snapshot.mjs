// Usage: node snapshot.mjs <baseUrl> <path1> [path2 ...]
import { chromium } from 'playwright';
import { mkdirSync } from 'node:fs';
import { join } from 'node:path';

const [baseUrl, ...paths] = process.argv.slice(2);
if (!baseUrl) {
  console.error('Usage: node snapshot.mjs <baseUrl> <path1> [path2 ...]');
  process.exit(1);
}
const pages = paths.length ? paths : ['/'];
const viewports = {
  desktop: { width: 1440, height: 900 },
  mobile: { width: 390, height: 844 },
};
const themes = ['light', 'dark'];

const stamp = new Date().toISOString().replace(/[:.]/g, '-');
const outDir = join('snapshots', stamp);
mkdirSync(outDir, { recursive: true });

const browser = await chromium.launch();
let failures = 0;
try {
  for (const [vpName, viewport] of Object.entries(viewports)) {
    for (const theme of themes) {
      const context = await browser.newContext({
        viewport,
        colorScheme: theme,
        storageState: process.env.SNAPSHOT_STORAGE_STATE || undefined,
      });
      const page = await context.newPage();
      const errors = [];
      page.on('console', (m) => m.type() === 'error' && errors.push(m.text()));
      page.on('pageerror', (e) => errors.push(e.message));

      for (const p of pages) {
        const url = new URL(p, baseUrl).toString();
        const slug = p === '/' ? 'home' : p.replace(/^\/|\/$/g, '').replace(/[^\w-]+/g, '_');
        const file = join(outDir, `${slug}-${vpName}-${theme}.png`);
        errors.length = 0;
        try {
          const res = await page.goto(url, { waitUntil: 'networkidle', timeout: 30000 });
          await page.screenshot({ path: file, fullPage: true });
          const status = res ? res.status() : 'n/a';
          console.log(`saved ${file} (HTTP ${status})`);
          if (errors.length) console.log(`  console errors: ${errors.join(' | ')}`);
        } catch (e) {
          failures++;
          console.error(`FAILED ${url} [${vpName}/${theme}]: ${e.message}`);
        }
      }
      await context.close();
    }
  }
} finally {
  await browser.close();
}
console.log(`\nSnapshots in ${outDir}`);
process.exit(failures ? 1 : 0);
