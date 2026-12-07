// Publish screenshots so they can be embedded in a PR description.
//
// Usage: node publish.mjs <snapshot-dir> <name>
//   <snapshot-dir>  folder of .png files produced by snapshot.mjs
//   <name>          folder name on the snapshots branch, e.g. "issue-2-h2-flyway"
//
// The images are committed to the orphan branch `pr-snapshots` (never merged into main),
// under <name>/<timestamp>/, and pushed to origin. The script prints a Markdown block
// with the embedded images, ready to paste into the PR body.
import { execFileSync } from 'node:child_process';
import { cpSync, mkdtempSync, readdirSync, rmSync, mkdirSync } from 'node:fs';
import { join, resolve } from 'node:path';
import { tmpdir } from 'node:os';

const BRANCH = 'pr-snapshots';
const [srcDir, name] = process.argv.slice(2);
if (!srcDir || !name || !/^[\w.-]+$/.test(name)) {
  console.error('Usage: node publish.mjs <snapshot-dir> <name>   (name: letters, digits, . _ -)');
  process.exit(1);
}
const files = readdirSync(srcDir).filter((f) => f.endsWith('.png')).sort();
if (!files.length) {
  console.error(`No .png files in ${srcDir}`);
  process.exit(1);
}

const git = (args, opts = {}) => execFileSync('git', args, { encoding: 'utf8', ...opts }).trim();
const repoRoot = git(['rev-parse', '--show-toplevel']);
const remoteUrl = git(['remote', 'get-url', 'origin']);
const slug = remoteUrl.match(/github\.com[:/](.+?)(?:\.git)?$/)?.[1];
if (!slug) throw new Error(`origin is not a GitHub remote: ${remoteUrl}`);

const work = mkdtempSync(join(tmpdir(), 'pr-snapshots-'));
const wt = join(work, 'wt');
try {
  const remoteHasBranch = git(['ls-remote', '--heads', 'origin', BRANCH], { cwd: repoRoot }) !== '';
  if (remoteHasBranch) {
    git(['fetch', '-q', 'origin', `${BRANCH}:refs/remotes/origin/${BRANCH}`], { cwd: repoRoot });
    git(['worktree', 'add', '-q', '--detach', wt, `origin/${BRANCH}`], { cwd: repoRoot });
  } else {
    git(['worktree', 'add', '-q', '--detach', wt], { cwd: repoRoot });
    git(['checkout', '-q', '--orphan', `${BRANCH}-tmp`], { cwd: wt });
    git(['rm', '-rq', '--cached', '.'], { cwd: wt });
    git(['clean', '-fdxq'], { cwd: wt });
  }

  const stamp = new Date().toISOString().replace(/[:.]/g, '-');
  const rel = `${name}/${stamp}`;
  mkdirSync(join(wt, rel), { recursive: true });
  for (const f of files) cpSync(resolve(srcDir, f), join(wt, rel, f));

  git(['add', rel], { cwd: wt });
  git(['commit', '-q', '-m', `snapshots: ${rel}`], { cwd: wt });
  git(['push', '-q', 'origin', `HEAD:refs/heads/${BRANCH}`], { cwd: wt });

  const base = `https://raw.githubusercontent.com/${slug}/${BRANCH}/${rel}`;
  const lines = ['## Snapshots', ''];
  for (const f of files) {
    const label = f.replace(/\.png$/, '');
    lines.push(`**${label}**`, '', `![${label}](${base}/${f})`, '');
  }
  console.log(lines.join('\n'));
} finally {
  try { git(['worktree', 'remove', '--force', wt], { cwd: repoRoot }); } catch {}
  try { git(['branch', '-D', `${BRANCH}-tmp`], { cwd: repoRoot, stdio: 'ignore' }); } catch {}
  rmSync(work, { recursive: true, force: true });
}
