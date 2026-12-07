import { EmptyState, Page } from './Page';

export function AppliedPage() {
  return (
    <Page title="Applied" description="Jobs you have marked as applied.">
      <EmptyState title="Nothing applied yet">
        Mark a job as applied from the openings list and it will be tracked here.
      </EmptyState>
    </Page>
  );
}
