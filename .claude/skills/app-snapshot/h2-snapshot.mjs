// Log into the H2 web console (dev profile) and screenshot the schema and query results.
//
// Usage: node h2-snapshot.mjs <baseUrl> <jdbcUrl> <outDir> [sql1] [sql2 ...]
//   e.g. node h2-snapshot.mjs http://localhost:8080 "jdbc:h2:file:./data/jobsearch;AUTO_SERVER=TRUE" out \
//        "SELECT * FROM \"flyway_schema_history\""
//
// Each SQL argument may be prefixed with "label::" to name its file (h2-<label>.png); otherwise h2-query-<n>.png.
// Saves h2-schema.png (table tree) plus one image per SQL statement. User `sa`, empty password.
// Use a relative JDBC URL (as in application.yml) so no local user paths end up in published images.
// Prints OUTPUT_DIR=<outDir> on the last line.
import { chromium } from 'playwright';
import { mkdirSync } from 'node:fs';
import { join } from 'node:path';

const [baseUrl, jdbcUrl, outDir, ...queries] = process.argv.slice(2);
if (!baseUrl || !jdbcUrl || !outDir) {
  console.error('Usage: node h2-snapshot.mjs <baseUrl> <jdbcUrl> <outDir> [sql1] [sql2 ...]');
  process.exit(1);
}
mkdirSync(outDir, { recursive: true });

const browser = await chromium.launch();
try {
  const page = await browser.newPage({ viewport: { width: 1440, height: 900 } });
  await page.goto(new URL('/h2-console/', baseUrl).toString(), { waitUntil: 'networkidle' });

  // The login form is in the main frame or the first child frame, depending on the H2 version.
  const loginFrame = page.frames().find((f) => f.url().includes('login.jsp')) ?? page.mainFrame();
  await loginFrame.fill('input[name="url"]', jdbcUrl);
  await loginFrame.fill('input[name="user"]', 'sa');
  await loginFrame.fill('input[name="password"]', '');
  await loginFrame.click('input[type="button"][value="Connect"], input[value="Connect"]');
  await page.waitForTimeout(1500);

  const menu = () => page.frames().find((f) => f.name() === 'h2menu');
  if (!menu()) throw new Error('Login failed: h2menu frame not found (check the JDBC URL)');

  const schemaFile = join(outDir, 'h2-schema.png');
  await page.screenshot({ path: schemaFile, fullPage: true });
  console.log(`saved ${schemaFile}`);

  for (const [i, arg] of queries.entries()) {
    // Optional label prefix: "flyway-history::SELECT ..." saves h2-flyway-history.png
    const sep = arg.indexOf('::');
    const label = sep > 0 ? arg.slice(0, sep) : `query-${i + 1}`;
    const sql = sep > 0 ? arg.slice(sep + 2) : arg;
    const query = page.frames().find((f) => f.name() === 'h2query');
    await query.fill('#sql', sql);
    await query.click('input[type="button"][value="Run"]');
    await page.waitForTimeout(1500);
    const file = join(outDir, `h2-${label}.png`);
    await page.screenshot({ path: file, fullPage: true });
    console.log(`saved ${file}  (${sql})`);
  }
} finally {
  await browser.close();
}
console.log(`OUTPUT_DIR=${outDir}`);
