import { useState } from 'react';
import type { FormEvent } from 'react';
import { ApiError, useCreateQuery, useDeleteQuery, usePollSource, useQueries, useSources } from '../api';
import type { JobSource, JobSourceStatus } from '../api';
import { ErrorState, LoadingRows } from '../components/States';
import { fullDate, relativeTime } from '../components/time';
import { EmptyState, Page } from './Page';
import styles from './SourcesPage.module.css';

const STATUS_LABEL: Record<JobSourceStatus, string> = {
  ACTIVE: 'Active',
  NEEDS_LOGIN: 'Needs login',
  PAUSED_CHECKPOINT: 'Paused: checkpoint',
};

export function SourcesPage() {
  const sources = useSources();
  return (
    <Page title="Sources" description="Job sources and the searches polled on each of them.">
      {sources.isPending ? (
        <LoadingRows rows={2} />
      ) : sources.isError ? (
        <ErrorState error={sources.error} onRetry={() => void sources.refetch()} />
      ) : sources.data.length === 0 ? (
        <EmptyState title="No sources configured">
          Add a job source, such as LinkedIn, and the searches to run on it.
        </EmptyState>
      ) : (
        <div className={styles.grid}>
          {sources.data.map((source) => (
            <SourceCard key={source.id} source={source} />
          ))}
        </div>
      )}
    </Page>
  );
}

function SourceCard({ source }: { source: JobSource }) {
  const poll = usePollSource();
  const result = poll.data;
  const statusClass = source.status === 'ACTIVE' ? styles.ok : styles.warn;

  return (
    <section className={styles.card} aria-labelledby={`source-${source.id}`}>
      <header className={styles.header}>
        <div>
          <h2 id={`source-${source.id}`} className={styles.name}>
            {source.name}
          </h2>
          <p className={styles.meta}>
            {source.type} · every {formatInterval(source.pollIntervalSeconds)} ·{' '}
            {source.enabled ? 'enabled' : 'disabled'}
          </p>
        </div>
        <span className={`${styles.badge} ${statusClass}`}>{STATUS_LABEL[source.status]}</span>
      </header>
      {source.statusReason && <p className={styles.reason}>{source.statusReason}</p>}

      <div className={styles.actions}>
        <button
          type="button"
          className={styles.primary}
          disabled={poll.isPending || !source.enabled || source.status !== 'ACTIVE'}
          onClick={() => poll.mutate(source.id)}
        >
          {poll.isPending ? 'Polling…' : 'Poll now'}
        </button>
        <span className={styles.result} aria-live="polite">
          {result &&
            `Polled ${result.queries} ${result.queries === 1 ? 'search' : 'searches'}: fetched ${result.fetched}, ${result.saved} new` +
              (result.failedQueries ? `, ${result.failedQueries} failed` : '')}
          {poll.isError && (poll.error instanceof ApiError ? poll.error.message : 'Poll failed')}
        </span>
      </div>

      <QueryList source={source} />
    </section>
  );
}

function QueryList({ source }: { source: JobSource }) {
  const queries = useQueries(source.id);
  const remove = useDeleteQuery(source.id);
  return (
    <div className={styles.queries}>
      <h3 className={styles.subheading}>Searches</h3>
      {queries.isPending ? (
        <LoadingRows rows={1} />
      ) : queries.isError ? (
        <ErrorState error={queries.error} onRetry={() => void queries.refetch()} />
      ) : queries.data.length === 0 ? (
        <p className={styles.meta}>No searches yet.</p>
      ) : (
        <ul className={styles.queryList}>
          {queries.data.map((q) => (
            <li key={q.id} className={styles.query}>
              <span>
                <strong>{q.keywords}</strong>
                {q.location && ` · ${q.location}`}
                {q.remote && ' · remote'}
                {!q.enabled && ' · disabled'}
              </span>
              <span className={styles.added} title={fullDate(q.createdAt)}>
                added {relativeTime(q.createdAt)}
              </span>
              <button
                type="button"
                className={styles.link}
                aria-label={`Delete search ${q.keywords}`}
                disabled={remove.isPending}
                onClick={() => remove.mutate(q.id)}
              >
                Delete
              </button>
            </li>
          ))}
        </ul>
      )}
      <AddQueryForm sourceId={source.id} />
    </div>
  );
}

function AddQueryForm({ sourceId }: { sourceId: number }) {
  const create = useCreateQuery(sourceId);
  const [keywords, setKeywords] = useState('');
  const [location, setLocation] = useState('');
  const [remote, setRemote] = useState(false);
  const error = create.error instanceof ApiError ? create.error : undefined;

  function submit(e: FormEvent) {
    e.preventDefault();
    create.mutate(
      { keywords, ...(location.trim() ? { location } : {}), remote },
      {
        onSuccess: () => {
          setKeywords('');
          setLocation('');
          setRemote(false);
        },
      },
    );
  }

  const keywordsError = error?.fieldError('keywords');
  const locationError = error?.fieldError('location');
  return (
    <form className={styles.form} onSubmit={submit} noValidate>
      <div className={styles.field}>
        <label htmlFor={`kw-${sourceId}`}>Keywords</label>
        <input
          id={`kw-${sourceId}`}
          value={keywords}
          onChange={(e) => setKeywords(e.target.value)}
          aria-invalid={keywordsError ? true : undefined}
          aria-describedby={keywordsError ? `kw-error-${sourceId}` : undefined}
        />
        {keywordsError && (
          <span id={`kw-error-${sourceId}`} className={styles.fieldError}>
            {keywordsError}
          </span>
        )}
      </div>
      <div className={styles.field}>
        <label htmlFor={`loc-${sourceId}`}>Location</label>
        <input
          id={`loc-${sourceId}`}
          value={location}
          onChange={(e) => setLocation(e.target.value)}
          aria-invalid={locationError ? true : undefined}
        />
        {locationError && <span className={styles.fieldError}>{locationError}</span>}
      </div>
      <label className={styles.check}>
        <input type="checkbox" checked={remote} onChange={(e) => setRemote(e.target.checked)} /> Remote
      </label>
      <button type="submit" className={styles.secondary} disabled={create.isPending}>
        Add search
      </button>
      {error && !keywordsError && !locationError && <p className={styles.fieldError}>{error.message}</p>}
    </form>
  );
}

function formatInterval(seconds: number): string {
  if (seconds % 3600 === 0) return `${seconds / 3600} h`;
  if (seconds % 60 === 0) return `${seconds / 60} min`;
  return `${seconds} s`;
}
