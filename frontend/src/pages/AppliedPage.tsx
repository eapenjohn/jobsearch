import { useSearchParams } from 'react-router';
import { useApplications, useMarkApplied } from '../api';
import { JobList } from '../components/JobList';
import { Pagination } from '../components/Pagination';
import { ErrorState, LoadingRows } from '../components/States';
import { EmptyState, Page } from './Page';

export function AppliedPage() {
  const [params, setParams] = useSearchParams();
  const page = Math.max(0, Number(params.get('page') ?? 0) || 0);
  const applications = useApplications(page);
  const markApplied = useMarkApplied();

  return (
    <Page title="Applied" description="Jobs you have marked as applied, most recent first.">
      {markApplied.isError && <ErrorState error={markApplied.error} />}
      {applications.isPending ? (
        <LoadingRows />
      ) : applications.isError ? (
        <ErrorState error={applications.error} onRetry={() => void applications.refetch()} />
      ) : applications.data.items.length === 0 ? (
        <EmptyState title="Nothing applied yet">
          Mark a job as applied from the openings list and it will be tracked here.
        </EmptyState>
      ) : (
        <>
          <JobList
            jobs={applications.data.items}
            timestamp="applied"
            onToggleApplied={(job, applied) => markApplied.mutate({ id: job.id, applied })}
          />
          <Pagination
            page={applications.data.page}
            totalPages={applications.data.totalPages}
            total={applications.data.total}
            onPage={(p) => setParams(p > 0 ? { page: String(p) } : {}, { replace: true })}
          />
        </>
      )}
    </Page>
  );
}
