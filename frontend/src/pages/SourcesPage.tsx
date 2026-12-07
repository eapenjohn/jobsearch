import { EmptyState, Page } from './Page';

export function SourcesPage() {
  return (
    <Page title="Sources" description="Job sources and the searches polled on each of them.">
      <EmptyState title="No sources configured">
        Add a job source, such as LinkedIn, and the searches to run on it.
      </EmptyState>
    </Page>
  );
}
