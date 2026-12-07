import { useEffect, useState } from 'react';
import { useSearchParams } from 'react-router';
import { useJobs, useMarkApplied, useStats } from '../api';
import type { JobFilter, SinceFilter, Stats } from '../api';
import { JobList } from '../components/JobList';
import { Pagination } from '../components/Pagination';
import { ErrorState, LoadingRows } from '../components/States';
import { EmptyState, Page } from './Page';
import styles from './OpeningsPage.module.css';

const WINDOWS: { value: SinceFilter; label: string; count?: (s: Stats) => number }[] = [
  { value: '1m', label: 'Last 1 min', count: (s) => s.newPostings.lastMinute },
  { value: '5m', label: '5 min', count: (s) => s.newPostings.last5Minutes },
  { value: '10m', label: '10 min', count: (s) => s.newPostings.last10Minutes },
  { value: '1h', label: '1 hour' },
  { value: 'all', label: 'All' },
];
const PAGE_SIZE = 20;
const SEARCH_DELAY_MS = 300;

function parseSince(value: string | null): SinceFilter {
  return WINDOWS.some((w) => w.value === value) ? (value as SinceFilter) : 'all';
}

export function OpeningsPage() {
  const [params, setParams] = useSearchParams();
  const since = parseSince(params.get('since'));
  const q = params.get('q') ?? '';
  const page = Math.max(0, Number(params.get('page') ?? 0) || 0);

  // The search box updates the URL 300 ms after the last keystroke.
  // If the URL's q changes from elsewhere (back button, a link), reset the box to it.
  const [search, setSearch] = useState(q);
  const [lastQ, setLastQ] = useState(q);
  if (q !== lastQ) {
    setLastQ(q);
    setSearch(q);
  }
  useEffect(() => {
    if (search === q) return;
    const timer = setTimeout(() => update({ q: search, page: '0' }), SEARCH_DELAY_MS);
    return () => clearTimeout(timer);
  });

  function update(changes: Record<string, string>) {
    const next = new URLSearchParams(params);
    for (const [key, value] of Object.entries(changes)) {
      if (!value || (key === 'since' && value === 'all') || (key === 'page' && value === '0'))
        next.delete(key);
      else next.set(key, value);
    }
    setParams(next, { replace: true });
  }

  const filter: JobFilter = { since, q, page, size: PAGE_SIZE };
  const jobs = useJobs(filter);
  const stats = useStats();
  const markApplied = useMarkApplied();

  return (
    <Page title="New openings" description="Job openings discovered from your sources, newest first.">
      <div className={styles.toolbar}>
        <div className={styles.windows} role="group" aria-label="Discovered within">
          {WINDOWS.map((w) => {
            const count = stats.data && w.count?.(stats.data);
            return (
              <button
                key={w.value}
                type="button"
                className={since === w.value ? `${styles.window} ${styles.active}` : styles.window}
                aria-pressed={since === w.value}
                onClick={() => update({ since: w.value, page: '0' })}
              >
                {w.label}
                {count !== undefined && <span className={styles.count}>{count}</span>}
              </button>
            );
          })}
        </div>
        <label className={styles.search}>
          <span className="visually-hidden">Search title or company</span>
          <input
            type="search"
            placeholder="Search title or company"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
          />
        </label>
      </div>

      <p className={styles.status} aria-live="polite">
        {jobs.isPlaceholderData
          ? 'Updating…'
          : jobs.data && `${jobs.data.total} ${jobs.data.total === 1 ? 'job' : 'jobs'}`}
        {jobs.dataUpdatedAt > 0 && !jobs.isPlaceholderData && (
          <span> · updated {new Date(jobs.dataUpdatedAt).toLocaleTimeString()} · refreshes every 30 s</span>
        )}
      </p>

      {markApplied.isError && <ErrorState error={markApplied.error} />}
      {jobs.isPending ? (
        <LoadingRows />
      ) : jobs.isError ? (
        <ErrorState error={jobs.error} onRetry={() => void jobs.refetch()} />
      ) : jobs.data.items.length === 0 ? (
        <EmptyState title={since === 'all' && !q ? 'No openings yet' : 'No openings match'}>
          {since === 'all' && !q
            ? 'New openings will appear here as soon as your sources are polled. Add a source to get started.'
            : 'Try a longer time window or a different search.'}
        </EmptyState>
      ) : (
        <div className={jobs.isPlaceholderData ? styles.stale : undefined} aria-busy={jobs.isPlaceholderData}>
          <JobList
            jobs={jobs.data.items}
            onToggleApplied={(job, applied) => markApplied.mutate({ id: job.id, applied })}
          />
          <Pagination
            page={jobs.data.page}
            totalPages={jobs.data.totalPages}
            total={jobs.data.total}
            onPage={(p) => update({ page: String(p) })}
          />
        </div>
      )}
    </Page>
  );
}
