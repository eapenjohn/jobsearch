import type { JobPosting } from '../api';
import { fullDate, relativeTime } from './time';
import styles from './JobList.module.css';

interface JobListProps {
  jobs: JobPosting[];
  /** Called with the job and the new applied value. */
  onToggleApplied: (job: JobPosting, applied: boolean) => void;
  /** Which timestamp to show: when it was found (openings) or when you applied. */
  timestamp?: 'discovered' | 'applied';
}

export function JobList({ jobs, onToggleApplied, timestamp = 'discovered' }: JobListProps) {
  return (
    <ul className={styles.list}>
      {jobs.map((job) => {
        const time = timestamp === 'applied' ? job.appliedAt : job.discoveredAt;
        return (
          <li key={job.id} className={styles.card}>
            <div className={styles.main}>
              <a className={styles.title} href={job.url} target="_blank" rel="noopener noreferrer">
                {job.title}
              </a>
              <p className={styles.meta}>
                {[job.company, job.location].filter(Boolean).join(' · ') || 'Company not listed'}
              </p>
              <p className={styles.sub}>
                <span className={styles.source}>{job.source.name}</span>
                {time && (
                  <time dateTime={time} title={fullDate(time)}>
                    {timestamp === 'applied' ? 'Applied ' : 'Found '}
                    {relativeTime(time)}
                  </time>
                )}
              </p>
            </div>
            <button
              type="button"
              className={job.applied ? `${styles.toggle} ${styles.applied}` : styles.toggle}
              aria-pressed={job.applied}
              aria-label={job.applied ? `Unmark ${job.title} as applied` : `Mark ${job.title} as applied`}
              onClick={() => onToggleApplied(job, !job.applied)}
            >
              {job.applied ? '✓ Applied' : 'Mark as applied'}
            </button>
          </li>
        );
      })}
    </ul>
  );
}
