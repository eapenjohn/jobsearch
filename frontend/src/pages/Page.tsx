import type { ReactNode } from 'react';
import styles from './Page.module.css';

interface PageProps {
  title: string;
  description: string;
  children?: ReactNode;
}

/** Standard page frame: heading, one-line description, then content. */
export function Page({ title, description, children }: PageProps) {
  return (
    <section aria-labelledby="page-title">
      <header className={styles.header}>
        <h1 id="page-title" className={styles.title}>
          {title}
        </h1>
        <p className={styles.description}>{description}</p>
      </header>
      {children}
    </section>
  );
}

interface EmptyStateProps {
  title: string;
  children: ReactNode;
}

export function EmptyState({ title, children }: EmptyStateProps) {
  return (
    <div className={styles.empty} role="status">
      <h2 className={styles.emptyTitle}>{title}</h2>
      <p className={styles.emptyText}>{children}</p>
    </div>
  );
}
