import styles from './Pagination.module.css';

interface PaginationProps {
  page: number;
  totalPages: number;
  total: number;
  onPage: (page: number) => void;
}

export function Pagination({ page, totalPages, total, onPage }: PaginationProps) {
  if (totalPages <= 1) return null;
  return (
    <nav className={styles.pagination} aria-label="Pagination">
      <button type="button" className={styles.button} disabled={page <= 0} onClick={() => onPage(page - 1)}>
        ← Previous
      </button>
      <span className={styles.info}>
        Page {page + 1} of {totalPages} · {total} jobs
      </span>
      <button
        type="button"
        className={styles.button}
        disabled={page >= totalPages - 1}
        onClick={() => onPage(page + 1)}
      >
        Next →
      </button>
    </nav>
  );
}
