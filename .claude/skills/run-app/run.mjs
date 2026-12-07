#!/usr/bin/env node
// Run the jobsearch app end to end: backend (Spring Boot jar) + frontend (Vite dev server).
//
// Usage: node .claude/skills/run-app/run.mjs <command> [options]
//
// Commands
//   start     build the backend (unless --skip-build), start backend + frontend, wait until both answer
//   stop      stop the processes started by `start` (and anything else listening on the two ports)
//   restart   stop, then start
//   status    show what is running and whether it answers
//   seed      create the demo source (FAKE) and a search query, idempotently (dev profile)
//   check     end-to-end check: health, frontend, /api proxy, poll the demo source, stored postings, UI screenshots
//   logs      print the last lines of both logs (--lines=40)
//   clear-demo  delete demo (FAKE) sources, searches and postings via the dev API (the backend backs up first)
//
// Options
//   --backend-port=8080   --frontend-port=5173   --profile=dev (use --profile= for none)
//   --skip-build          --data-dir=<dir> (default backend/app/data)   --lines=40
//   --no-seed             (check) don't create the demo source; skip the poll and postings steps
//
// State (PIDs, logs, screenshots) is kept in <repo>/.run/, which is git-ignored.
import { spawn, spawnSync } from 'node:child_process';
import { existsSync, mkdirSync, openSync, readFileSync, readdirSync, rmSync, writeFileSync } from 'node:fs';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const IS_WIN = process.platform === 'win32';
const ROOT = resolve(dirname(fileURLToPath(import.meta.url)), '../../..');
const RUN_DIR = join(ROOT, '.run');
const STATE = join(RUN_DIR, 'state.json');
const SNAPSHOT_DIR = join(ROOT, '.claude', 'skills', 'app-snapshot');

const [command = 'status', ...rest] = process.argv.slice(2);
const opt = (name, def) => {
  const a = rest.find((x) => x === `--${name}` || x.startsWith(`--${name}=`));
  if (!a) return def;
  return a.includes('=') ? a.slice(a.indexOf('=') + 1) : true;
};
const backendPort = Number(opt('backend-port', 8080));
const frontendPort = Number(opt('frontend-port', 5173));
const profile = String(opt('profile', 'dev'));
const skipBuild = opt('skip-build', false) === true;
const dataDir = opt('data-dir', null);
const backendUrl = `http://localhost:${backendPort}`;
const frontendUrl = `http://localhost:${frontendPort}`;
const DEMO_SOURCE = 'Demo source';

const log = (...m) => console.log(...m);
const ok = (m) => log(`  ✓ ${m}`);
const bad = (m) => log(`  ✗ ${m}`);
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

// --- helpers ------------------------------------------------------------------------------

async function http(url, init = {}) {
  try {
    const res = await fetch(url, { ...init, signal: AbortSignal.timeout(init.timeout ?? 5000) });
    const text = await res.text();
    let json = null;
    try { json = JSON.parse(text); } catch { /* not JSON */ }
    return { status: res.status, type: res.headers.get('content-type') ?? '', text, json };
  } catch (e) {
    return { status: 0, type: '', text: String(e.cause?.code ?? e.message), json: null };
  }
}

async function waitFor(name, probe, timeoutMs) {
  const until = Date.now() + timeoutMs;
  while (Date.now() < until) {
    if (await probe()) return true;
    await sleep(1500);
  }
  bad(`${name} did not come up within ${timeoutMs / 1000}s (see: run.mjs logs)`);
  return false;
}

const backendUp = async () => (await http(`${backendUrl}/actuator/health`)).json?.status === 'UP';
const frontendUp = async () => (await http(frontendUrl)).status === 200;

function readState() {
  try { return JSON.parse(readFileSync(STATE, 'utf8')); } catch { return {}; }
}
function writeState(s) {
  mkdirSync(RUN_DIR, { recursive: true });
  writeFileSync(STATE, JSON.stringify(s, null, 2));
}

/** PIDs listening on a TCP port. */
function pidsOnPort(port) {
  if (IS_WIN) {
    // No "-p tcp": that lists IPv4 only, and Vite listens on IPv6 ([::1]).
    const out = spawnSync('netstat', ['-ano'], { encoding: 'utf8' }).stdout ?? '';
    return [...new Set(out.split(/\r?\n/)
      .filter((l) => /LISTENING/i.test(l) && new RegExp(`:${port}\\s`).test(l))
      .map((l) => Number(l.trim().split(/\s+/).pop()))
      .filter((p) => p > 0))];
  }
  const out = spawnSync('lsof', ['-t', `-iTCP:${port}`, '-sTCP:LISTEN'], { encoding: 'utf8' }).stdout ?? '';
  return out.split(/\s+/).filter(Boolean).map(Number);
}

function killTree(pid) {
  if (!pid) return;
  if (IS_WIN) spawnSync('taskkill', ['/PID', String(pid), '/T', '/F'], { stdio: 'ignore' });
  else { try { process.kill(-pid, 'SIGTERM'); } catch { try { process.kill(pid, 'SIGTERM'); } catch { /* gone */ } } }
}

/** On Windows, .cmd scripts (npm, mvnw.cmd) must run through cmd.exe; elsewhere run them directly. */
function viaShell(cmd, args) {
  return IS_WIN && !/java(.exe)?$/i.test(cmd) ? ['cmd.exe', ['/d', '/s', '/c', cmd, ...args]] : [cmd, args];
}

function run(cmd, args, cwd, extraEnv = {}) {
  const [c, a] = viaShell(cmd, args);
  const r = spawnSync(c, a, { cwd, stdio: 'inherit', env: { ...process.env, ...extraEnv } });
  return r.status === 0;
}

function startDetached(cmd, args, cwd, logFile, extraEnv = {}) {
  mkdirSync(RUN_DIR, { recursive: true });
  const fd = openSync(logFile, 'w');
  const [c, a] = viaShell(cmd, args);
  const child = spawn(c, a, {
    cwd, detached: true, stdio: ['ignore', fd, fd], env: { ...process.env, ...extraEnv }, windowsHide: true,
  });
  child.unref();
  return child.pid;
}

function backendJar() {
  const target = join(ROOT, 'backend', 'app', 'target');
  if (!existsSync(target)) return null;
  const jar = readdirSync(target).find((f) => /^jobsearch-app-.*\.jar$/.test(f) && !f.endsWith('.original'));
  return jar ? join(target, jar) : null;
}

function javaCmd() {
  const home = process.env.JAVA_HOME;
  if (home && existsSync(join(home, 'bin', IS_WIN ? 'java.exe' : 'java'))) return join(home, 'bin', 'java');
  return 'java';
}

// --- commands -----------------------------------------------------------------------------

async function start() {
  log(`Starting jobsearch (profile: ${profile || 'none'}, backend :${backendPort}, frontend :${frontendPort})`);
  for (const [name, port] of [['backend', backendPort], ['frontend', frontendPort]]) {
    if (pidsOnPort(port).length) {
      bad(`port ${port} (${name}) is already in use. Run "run.mjs status", or "run.mjs stop" to free it.`);
      process.exitCode = 1;
      return;
    }
  }

  const backendDir = join(ROOT, 'backend');
  if (!skipBuild) {
    log('Building the backend (mvnw install -DskipTests)...');
    const mvnw = join(backendDir, IS_WIN ? 'mvnw.cmd' : 'mvnw');
    if (!run(mvnw, ['-B', '-q', 'install', '-DskipTests'], backendDir)) {
      bad('backend build failed');
      process.exitCode = 1;
      return;
    }
  }
  const jar = backendJar();
  if (!jar) {
    bad('backend jar not found in backend/app/target; run without --skip-build');
    process.exitCode = 1;
    return;
  }

  const frontendDir = join(ROOT, 'frontend');
  if (!existsSync(join(frontendDir, 'node_modules'))) {
    log('Installing frontend dependencies (npm install)...');
    if (!run('npm', ['install', '--no-audit', '--no-fund'], frontendDir)) {
      bad('npm install failed');
      process.exitCode = 1;
      return;
    }
  }

  // The backend runs from backend/app so the default ./data folder matches `spring-boot:run` and the README.
  const appDir = join(ROOT, 'backend', 'app');
  const backendArgs = ['-jar', jar, `--server.port=${backendPort}`];
  if (profile) backendArgs.push(`--spring.profiles.active=${profile}`);
  const backendEnv = dataDir ? { JOBSEARCH_DATA_DIR: resolve(String(dataDir)) } : {};
  const backendPid = startDetached(javaCmd(), backendArgs, appDir, join(RUN_DIR, 'backend.log'), backendEnv);
  const frontendPid = startDetached('npm', ['run', 'dev', '--', '--port', String(frontendPort), '--strictPort'],
    frontendDir, join(RUN_DIR, 'frontend.log'), { BACKEND_URL: backendUrl });
  writeState({ backendPid, frontendPid, backendPort, frontendPort, profile, startedAt: new Date().toISOString() });

  log('Waiting for the backend and frontend to answer...');
  const [b, f] = await Promise.all([waitFor('backend', backendUp, 180_000), waitFor('frontend', frontendUp, 90_000)]);
  if (b) ok(`backend   ${backendUrl}  (health UP)`);
  if (f) ok(`frontend  ${frontendUrl}`);
  if (b && profile.split(',').includes('dev')) ok(`H2 console ${backendUrl}/h2-console  (JDBC jdbc:h2:file:./data/jobsearch;AUTO_SERVER=TRUE, user sa)`);
  if (!(b && f)) process.exitCode = 1;
  else log(`\nRunning. Logs: .run/backend.log, .run/frontend.log. Stop with: node .claude/skills/run-app/run.mjs stop`);
}

async function stop() {
  const s = readState();
  const ports = [s.backendPort ?? backendPort, s.frontendPort ?? frontendPort];
  killTree(s.backendPid);
  killTree(s.frontendPid);
  await sleep(1000);
  for (const port of ports) for (const pid of pidsOnPort(port)) killTree(pid);
  await sleep(1000);
  const left = ports.filter((p) => pidsOnPort(p).length);
  if (left.length) { bad(`still listening on ${left.join(', ')}`); process.exitCode = 1; }
  else ok(`stopped (ports ${ports.join(' and ')} are free)`);
  rmSync(STATE, { force: true });
}

async function status() {
  const s = readState();
  log(`Backend  ${backendUrl}: ${(await backendUp()) ? 'UP' : 'not answering'}  (listening PIDs: ${pidsOnPort(backendPort).join(', ') || 'none'})`);
  log(`Frontend ${frontendUrl}: ${(await frontendUp()) ? 'serving' : 'not answering'}  (listening PIDs: ${pidsOnPort(frontendPort).join(', ') || 'none'})`);
  if (s.startedAt) log(`Started by run.mjs at ${s.startedAt} with profile '${s.profile}'`);
}

/** Runs SQL through the H2 web console (dev profile) using the app-snapshot helper. */
function h2(sql, label) {
  const out = join(RUN_DIR, 'h2');
  const r = spawnSync('node', [join(SNAPSHOT_DIR, 'h2-snapshot.mjs'), backendUrl,
    'jdbc:h2:file:./data/jobsearch;AUTO_SERVER=TRUE', out, `${label}::${sql}`], { encoding: 'utf8' });
  return r.status === 0;
}

async function seed() {
  log('Seeding the demo source...');
  if (!(await backendUp())) { bad('backend is not running; start it first'); process.exitCode = 1; return null; }

  const sources = await http(`${backendUrl}/api/sources`);
  if (sources.status === 200 && Array.isArray(sources.json)) {
    let demo = sources.json.find((x) => x.name === DEMO_SOURCE);
    if (!demo) {
      const created = await http(`${backendUrl}/api/sources`, {
        method: 'POST', headers: { 'content-type': 'application/json' },
        body: JSON.stringify({ name: DEMO_SOURCE, type: 'FAKE', pollIntervalSeconds: 60 }),
      });
      if (created.status !== 201) { bad(`creating the source failed: HTTP ${created.status} ${created.text}`); return null; }
      demo = created.json;
      await http(`${backendUrl}/api/sources/${demo.id}/queries`, {
        method: 'POST', headers: { 'content-type': 'application/json' },
        body: JSON.stringify({ keywords: 'kotlin', location: 'Berlin' }),
      });
      ok(`created '${DEMO_SOURCE}' (id ${demo.id}) with query 'kotlin' via the REST API`);
    } else ok(`'${DEMO_SOURCE}' already exists (id ${demo.id})`);
    return demo.id;
  }

  // No sources API yet: insert through the H2 console (dev profile only).
  if (!profile.split(',').includes('dev')) { bad('no /api/sources endpoint and no dev profile (H2 console); cannot seed'); return null; }
  const sql = [
    `INSERT INTO job_source (name, type, poll_interval_seconds) SELECT '${DEMO_SOURCE}', 'FAKE', 60 WHERE NOT EXISTS (SELECT 1 FROM job_source WHERE name = '${DEMO_SOURCE}')`,
    `INSERT INTO search_query (source_id, keywords, location) SELECT id, 'kotlin', 'Berlin' FROM job_source s WHERE name = '${DEMO_SOURCE}' AND NOT EXISTS (SELECT 1 FROM search_query q WHERE q.source_id = s.id)`,
    `SELECT id FROM job_source WHERE name = '${DEMO_SOURCE}'`,
  ].join('; ');
  if (!h2(sql, 'seed')) { bad('seeding through the H2 console failed'); return null; }
  // Find its id: /api/stats lists every source with its id and name.
  const stats = await http(`${backendUrl}/api/stats`);
  const id = stats.json?.sources?.find?.((x) => x.name === DEMO_SOURCE)?.sourceId;
  if (id == null) { bad('demo source inserted, but its id could not be found via /api/stats'); return null; }
  ok(`'${DEMO_SOURCE}' (id ${id}) with query 'kotlin' is in the database (via H2 console; the sources API is not available yet)`);
  return id;
}

async function check() {
  log('End-to-end check');
  let pass = true;
  const step = (cond, good, fail) => { if (cond) ok(good); else { bad(fail); pass = false; } return cond; };

  const health = await http(`${backendUrl}/actuator/health`);
  step(health.json?.status === 'UP', `backend health UP (${backendUrl})`, `backend not healthy: ${health.status} ${health.text.slice(0, 80)}`);

  const ui = await http(frontendUrl);
  step(ui.status === 200 && ui.text.includes('id="root"'), `frontend serves the app (${frontendUrl})`, `frontend not serving: ${ui.status}`);

  // A path that doesn't exist: through the proxy it must come back as Spring's JSON 404, not Vite's index.html.
  const proxied = await http(`${frontendUrl}/api/__run_app_proxy_check`, { headers: { accept: 'application/json' } });
  step(proxied.status === 404 && proxied.type.includes('json'), 'frontend /api proxy reaches the backend',
    `proxy not reaching the backend (got ${proxied.status} ${proxied.type})`);

  // --no-seed: check without creating demo data (e.g. right after clear-demo); skips the poll and postings steps.
  if (opt('no-seed', false) === true) {
    const jobs = await http(`${backendUrl}/api/jobs?size=1`);
    step(jobs.status === 200, `GET /api/jobs answers: ${jobs.json?.total} postings (demo source not seeded: --no-seed)`,
      `GET /api/jobs failed: ${jobs.status}`);
  }
  const sourceId = opt('no-seed', false) === true ? null : await seed();
  if (sourceId != null && step(true, 'demo source ready', '')) {
    const poll = await http(`${frontendUrl}/api/sources/${sourceId}/poll`, { method: 'POST', timeout: 60_000 });
    step(poll.status === 200 && poll.json?.queries >= 1,
      `poll through the UI proxy: ${poll.json?.queries} queries, fetched ${poll.json?.fetched}, new ${poll.json?.saved}`,
      `poll failed: ${poll.status} ${poll.text.slice(0, 120)}`);

    const jobs = await http(`${backendUrl}/api/jobs?sourceId=${sourceId}&size=5`);
    if (jobs.status === 200) {
      step(jobs.json?.total > 0, `stored postings visible through GET /api/jobs: ${jobs.json?.total}`, 'GET /api/jobs returned no postings');
    } else {
      step(h2(`SELECT COUNT(*) AS postings FROM job_posting WHERE source_id = ${sourceId}`, 'postings'),
        'stored postings checked in H2 (GET /api/jobs not available yet; see .run/h2/h2-postings.png)', 'could not query postings');
    }
  }

  // UI screenshots of the main pages, for a quick look or a PR.
  const shots = join(RUN_DIR, 'snapshots');
  rmSync(shots, { recursive: true, force: true });
  const snap = spawnSync('node', [join(SNAPSHOT_DIR, 'snapshot.mjs'), frontendUrl, '/', '/applied', '/sources',
    '--viewports=desktop', '--themes=light', `--out=${shots}`], { encoding: 'utf8', env: { ...process.env, MSYS_NO_PATHCONV: '1' } });
  step(snap.status === 0, `UI screenshots saved in .run/snapshots/`, `UI screenshots failed: ${(snap.stderr || snap.stdout).slice(0, 200)}`);

  log(pass ? '\nEND TO END: PASS' : '\nEND TO END: FAIL');
  if (!pass) process.exitCode = 1;
}

/** Deletes demo (FAKE) sources with their searches and postings through the dev-only API; the backend backs up first. */
async function clearDemo() {
  log('Clearing demo data...');
  if (!(await backendUp())) { bad('backend is not running; start it first (dev profile)'); process.exitCode = 1; return; }
  const res = await http(`${backendUrl}/api/dev/demo-data`, { method: 'DELETE', timeout: 60_000 });
  if (res.status === 404) {
    bad('DELETE /api/dev/demo-data not found: the backend must run in the dev profile and include #51');
    process.exitCode = 1;
    return;
  }
  if (res.status !== 200) { bad(`clearing failed: HTTP ${res.status} ${res.text.slice(0, 160)}`); process.exitCode = 1; return; }
  const r = res.json;
  if (r.sources === 0) { ok('no demo data found; nothing deleted'); return; }
  ok(`deleted ${r.sources} demo source(s), ${r.queries} search(es), ${r.postings} posting(s)`);
  if (r.backupFile) ok(`backup taken first: <data-dir>/${r.backupFile} (default data dir: backend/app/data)`);
  log('Tip: "check" re-creates the demo source; use "check --no-seed" to keep the database clean.');
}

function logs() {
  const n = Number(opt('lines', 40));
  for (const name of ['backend', 'frontend']) {
    const f = join(RUN_DIR, `${name}.log`);
    log(`===== ${name}.log (last ${n} lines) =====`);
    log(existsSync(f) ? readFileSync(f, 'utf8').split(/\r?\n/).slice(-n).join('\n') : '(no log yet)');
  }
}

const commands = { start, stop, status, seed: async () => { await seed(); }, check, logs, 'clear-demo': clearDemo,
  restart: async () => { await stop(); await start(); } };
if (!commands[command]) {
  console.error(`Unknown command "${command}". Use: ${Object.keys(commands).join(', ')}`);
  process.exit(2);
}
await commands[command]();
