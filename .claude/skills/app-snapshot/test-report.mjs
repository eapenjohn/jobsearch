// Render Maven Surefire results as an HTML page that snapshot.mjs can capture.
// Useful for backend PRs that add no endpoints or pages yet.
//
// Usage: node test-report.mjs --title="..." --out=report.html [--include=<regex>] <surefire-dir> [<surefire-dir> ...]
//   <surefire-dir>  e.g. backend/repository/target/surefire-reports
//   --include       only test classes whose fully qualified name matches the regex
import { readFileSync, readdirSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';

const args = process.argv.slice(2);
const opt = (name, def) => {
  const a = args.find((x) => x.startsWith(`--${name}=`));
  return a ? a.slice(name.length + 3) : def;
};
const dirs = args.filter((a) => !a.startsWith('--'));
const title = opt('title', 'Test results');
const out = opt('out', 'test-report.html');
const include = opt('include') ? new RegExp(opt('include')) : null;
if (!dirs.length) {
  console.error('Usage: node test-report.mjs --title="..." --out=report.html [--include=<regex>] <surefire-dir> [...]');
  process.exit(1);
}

const attr = (tag, name) => (tag.match(new RegExp(`\\s${name}="([^"]*)"`)) || [])[1] ?? '';
const unescape = (s) => s.replace(/&quot;/g, '"').replace(/&apos;/g, "'").replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&amp;/g, '&');
const esc = (s) => s.replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');

// Collect test cases grouped by class (nested JUnit classes are folded into their outer class).
const classes = new Map();
for (const dir of dirs) {
  const module = dir.replace(/\\/g, '/').split('/').slice(-3, -2)[0] ?? dir;
  for (const f of readdirSync(dir).filter((x) => /^TEST-.*\.xml$/.test(x))) {
    const xml = readFileSync(join(dir, f), 'utf8');
    for (const m of xml.matchAll(/<testcase\b([^>]*?)(\/>|>([\s\S]*?)<\/testcase>)/g)) {
      const head = m[1];
      const body = m[3] ?? '';
      const cls = unescape(attr(head, 'classname'));
      if (include && !include.test(cls)) continue;
      const status = /<(failure|error)\b/.test(body) ? 'failed' : /<skipped\b/.test(body) ? 'skipped' : 'passed';
      const key = `${module}|${cls.replace(/\$.*$/, '')}`;
      if (!classes.has(key)) classes.set(key, { module, cls: cls.replace(/\$.*$/, ''), cases: [] });
      const nested = cls.includes('$') ? cls.slice(cls.indexOf('$') + 1) + ' › ' : '';
      classes.get(key).cases.push({ name: nested + unescape(attr(head, 'name')).replace(/\(\)$/, ''), time: Number(attr(head, 'time') || 0), status });
    }
  }
}
const groups = [...classes.values()].sort((a, b) => (a.module + a.cls).localeCompare(b.module + b.cls));
const all = groups.flatMap((g) => g.cases);
const count = (s) => all.filter((c) => c.status === s).length;
if (!all.length) {
  console.error('No test cases found (check the directories and --include).');
  process.exit(1);
}

const icon = { passed: '✓', failed: '✗', skipped: '○' };
const rows = groups.map((g) => `
  <section>
    <h2><span class="module">${esc(g.module)}</span> ${esc(g.cls.split('.').pop())}
      <span class="pkg">${esc(g.cls.split('.').slice(0, -1).join('.'))}</span></h2>
    <table>${g.cases.map((c) => `
      <tr class="${c.status}"><td class="st">${icon[c.status]}</td><td>${esc(c.name)}</td><td class="t">${c.time.toFixed(3)} s</td></tr>`).join('')}
    </table>
  </section>`).join('');

const html = `<!doctype html><html><head><meta charset="utf-8"><title>${esc(title)}</title>
<style>
  :root { --bg:#f6f8fa; --card:#fff; --text:#1f2328; --muted:#59636e; --line:#d1d9e0; --ok:#1a7f37; --bad:#cf222e; --skip:#9a6700; }
  * { box-sizing: border-box; }
  body { margin:0; padding:24px; background:var(--bg); color:var(--text); font:14px/1.45 -apple-system, "Segoe UI", Helvetica, Arial, sans-serif; }
  h1 { margin:0 0 4px; font-size:20px; }
  .summary { margin:0 0 20px; color:var(--muted); }
  .summary b.ok { color:var(--ok); } .summary b.bad { color:var(--bad); } .summary b.skip { color:var(--skip); }
  section { background:var(--card); border:1px solid var(--line); border-radius:8px; margin:0 0 14px; overflow:hidden; }
  h2 { margin:0; padding:10px 14px; font-size:14px; border-bottom:1px solid var(--line); background:#f6f8fa; }
  .module { display:inline-block; padding:1px 8px; margin-right:6px; border-radius:10px; background:#ddf4ff; color:#0969da; font-size:12px; font-weight:600; }
  .pkg { color:var(--muted); font-weight:400; font-size:12px; margin-left:6px; }
  table { width:100%; border-collapse:collapse; }
  td { padding:6px 14px; border-top:1px solid #eef1f4; vertical-align:top; }
  tr:first-child td { border-top:0; }
  td.st { width:28px; font-weight:700; } td.t { width:90px; text-align:right; color:var(--muted); font-variant-numeric:tabular-nums; }
  tr.passed td.st { color:var(--ok); } tr.failed td.st, tr.failed td { color:var(--bad); } tr.skipped td.st { color:var(--skip); }
</style></head><body>
  <h1>${esc(title)}</h1>
  <p class="summary">${all.length} tests in ${groups.length} classes —
    <b class="ok">${count('passed')} passed</b>, <b class="bad">${count('failed')} failed</b>, <b class="skip">${count('skipped')} skipped</b></p>
  ${rows}
</body></html>`;

writeFileSync(out, html);
console.log(`wrote ${out}: ${all.length} tests, ${count('passed')} passed, ${count('failed')} failed, ${count('skipped')} skipped`);
