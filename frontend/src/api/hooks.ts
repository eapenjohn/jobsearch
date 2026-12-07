import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import type { QueryClient } from '@tanstack/react-query';
import { api } from './client';
import type { CreateSearchQueryRequest, JobFilter, JobPosting, PageResponse } from './types';

/** How often lists that show "new" postings refresh on their own. */
export const REFRESH_MS = 30_000;

export const keys = {
  jobs: ['jobs'] as const,
  jobList: (filter: JobFilter) => ['jobs', filter] as const,
  applications: (page: number) => ['applications', page] as const,
  stats: ['stats'] as const,
  sources: ['sources'] as const,
  queries: (sourceId: number) => ['sources', sourceId, 'queries'] as const,
};

export function useJobs(filter: JobFilter) {
  return useQuery({
    queryKey: keys.jobList(filter),
    queryFn: () => api.getJobs(filter),
    refetchInterval: REFRESH_MS,
    placeholderData: keepPreviousData,
  });
}

export function useApplications(page: number) {
  return useQuery({ queryKey: keys.applications(page), queryFn: () => api.getApplications(page) });
}

export function useStats() {
  return useQuery({ queryKey: keys.stats, queryFn: api.getStats, refetchInterval: REFRESH_MS });
}

export function useSources() {
  return useQuery({ queryKey: keys.sources, queryFn: api.getSources });
}

export function useQueries(sourceId: number) {
  return useQuery({ queryKey: keys.queries(sourceId), queryFn: () => api.getQueries(sourceId) });
}

function refreshJobData(client: QueryClient) {
  return Promise.all([
    client.invalidateQueries({ queryKey: keys.jobs }),
    client.invalidateQueries({ queryKey: ['applications'] }),
    client.invalidateQueries({ queryKey: keys.stats }),
  ]);
}

/**
 * Marks a job as applied (or not). Updates every cached job list immediately and rolls back
 * if the request fails; afterwards jobs, applications and stats are refetched.
 */
export function useMarkApplied() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: ({ id, applied }: { id: number; applied: boolean }) => api.markApplied(id, { applied }),
    onMutate: async ({ id, applied }) => {
      await client.cancelQueries({ queryKey: keys.jobs });
      const previous = client.getQueriesData<PageResponse<JobPosting>>({ queryKey: keys.jobs });
      client.setQueriesData<PageResponse<JobPosting>>(
        { queryKey: keys.jobs },
        (page) =>
          page && {
            ...page,
            items: page.items.map((job) =>
              job.id === id ? { ...job, applied, appliedAt: applied ? new Date().toISOString() : null } : job,
            ),
          },
      );
      return { previous };
    },
    onError: (_error, _vars, context) => {
      context?.previous.forEach(([key, data]) => client.setQueryData(key, data));
    },
    onSettled: () => refreshJobData(client),
  });
}

export function usePollSource() {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (sourceId: number) => api.pollSource(sourceId),
    onSuccess: () =>
      Promise.all([refreshJobData(client), client.invalidateQueries({ queryKey: keys.sources })]),
  });
}

export function useCreateQuery(sourceId: number) {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (body: CreateSearchQueryRequest) => api.createQuery(sourceId, body),
    onSuccess: () => client.invalidateQueries({ queryKey: keys.queries(sourceId) }),
  });
}

export function useDeleteQuery(sourceId: number) {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (queryId: number) => api.deleteQuery(sourceId, queryId),
    onSuccess: () => client.invalidateQueries({ queryKey: keys.queries(sourceId) }),
  });
}
