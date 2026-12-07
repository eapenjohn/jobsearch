import { EmptyState, Page } from './Page';

export function OpeningsPage() {
  return (
    <Page title="New openings" description="Job openings discovered from your sources, newest first.">
      <EmptyState title="No openings yet">
        New openings will appear here as soon as your sources are polled. Add a source to get started.
      </EmptyState>
    </Page>
  );
}
