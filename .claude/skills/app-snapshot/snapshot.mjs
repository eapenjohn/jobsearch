// Usage: node snapshot.mjs <baseUrl> <path1> [path2 ...] [--viewports=desktop,mobile] [--themes=light,dark] [--out=dir]
// Prints the output folder on the last line as: OUTPUT_DIR=<dir>
import { chromium } from 'playwright';
import { mkdirSync } from 'node:fs';
import { join } from 'node:path';

const args = process.argv.slice(2);
const opt = (name, def) => {
  const a = args.find((x) => x.startsWith(`--${name}=`));
  return a ? a.slice(name.length + 3) : def;
};
const [baseUrl, ...paths] = args.filter((a) => !a.startsWith('--'));
if (!baseUrl) {
  console.error('Usage: node snapshot.mjs <baseUrl> <path1> [path2 ...] [--viewports=desktop,mobile] [--themes=light,dark] [--out=dir]');
  process.exit(1);
}

const allViewports = {
  desktop: { width: 1440, height: 900 },
  mobile: { width: 390, height: 844 },
};
const viewportNames = opt('viewports', 'desktop,mobile').split(',');
const themes = opt('themes', 'light,dark').split(',');
for (const v of viewportNames) if (!allViewports[v]) throw new Error(`Unknown viewport "${v}"`);
for (const t of themes) if (!['light', 'dark'].includes(t)) throw new Error(`Unknown theme "${t}"`);

const pages = paths.length ? paths : ['/'];
const stamp = new Date().toISOString().replace(/[:.]/g, '-');
const outDir = opt('out', join('snapshots', stamp));
mkdirSync(outDir, { recursive: true });

const browser = await chromium.launch();
let failures = 0;
try {
  for (const vpName of viewportNames) {
    for (const theme of themes) {
      const context = await browser.newContext({
        viewport: allViewports[vpName],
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
          console.log(`saved ${file} (HTTP ${res ? res.status() : 'n/a'})`);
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
console.log(`OUTPUT_DIR=${outDir}`);
process.exit(failures ? 1 : 0);
