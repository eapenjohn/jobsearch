// The only module that talks HTTP. Components use the hooks in ./hooks.ts (lint forbids fetch elsewhere).
import type {
  CreateJobSourceRequest,
  CreateSearchQueryRequest,
  ErrorResponse,
  FieldError,
  JobFilter,
  JobPosting,
  JobSource,
  MarkAppliedRequest,
  PageResponse,
  PollResult,
  SearchQuery,
  Stats,
  UpdateJobSourceRequest,
} from './types';

const BASE = '/api';

/** Any failed API call. `fieldErrors` holds the backend's per-field validation messages. */
export class ApiError extends Error {
  readonly status: number;
  readonly code: string;
  readonly fieldErrors: FieldError[];

  constructor(status: number, code: string, message: string, fieldErrors: FieldError[] = []) {
    super(message);
    this.name = 'ApiError';
    this.status = status;
    this.code = code;
    this.fieldErrors = fieldErrors;
  }

  /** Message for one field, if the backend reported one. */
  fieldError(field: string): string | undefined {
    return this.fieldErrors.find((e) => e.field === field)?.message;
  }
}

function isErrorResponse(body: unknown): body is ErrorResponse {
  return typeof body === 'object' && body !== null && 'code' in body && 'message' in body;
}

async function request<T>(path: string, init: RequestInit = {}): Promise<T> {
  let response: Response;
  try {
    response = await fetch(`${BASE}${path}`, {
      ...init,
      headers: {
        Accept: 'application/json',
        ...(init.body ? { 'Content-Type': 'application/json' } : {}),
        ...init.headers,
      },
    });
  } catch {
    throw new ApiError(0, 'NETWORK_ERROR', 'Cannot reach the server. Is the backend running?');
  }
  if (response.status === 204) return undefined as T;

  const text = await response.text();
  let body: unknown = undefined;
  if (text) {
    try {
      body = JSON.parse(text);
    } catch {
      body = undefined;
    }
  }
  if (!response.ok) {
    if (isErrorResponse(body))
      throw new ApiError(response.status, body.code, body.message, body.fieldErrors ?? []);
    throw new ApiError(response.status, 'HTTP_ERROR', `Request failed with status ${response.status}`);
  }
  return body as T;
}

const json = (method: string, data: unknown): RequestInit => ({ method, body: JSON.stringify(data) });

export function jobsQueryString(filter: JobFilter): string {
  const params = new URLSearchParams();
  if (filter.since !== 'all') params.set('since', filter.since);
  if (filter.q.trim()) params.set('q', filter.q.trim());
  if (filter.applied !== undefined) params.set('applied', String(filter.applied));
  filter.sourceIds?.forEach((id) => params.append('sourceId', String(id)));
  params.set('page', String(filter.page));
  params.set('size', String(filter.size));
  return params.toString();
}

export const api = {
  getJobs: (filter: JobFilter) => request<PageResponse<JobPosting>>(`/jobs?${jobsQueryString(filter)}`),
  getJob: (id: number) => request<JobPosting>(`/jobs/${id}`),
  markApplied: (id: number, body: MarkAppliedRequest) =>
    request<JobPosting>(`/jobs/${id}/applied`, json('PATCH', body)),
  getApplications: (page = 0, size = 20) =>
    request<PageResponse<JobPosting>>(`/applications?page=${page}&size=${size}`),
  getStats: () => request<Stats>('/stats'),

  getSources: () => request<JobSource[]>('/sources'),
  createSource: (body: CreateJobSourceRequest) => request<JobSource>('/sources', json('POST', body)),
  updateSource: (id: number, body: UpdateJobSourceRequest) =>
    request<JobSource>(`/sources/${id}`, json('PUT', body)),
  deleteSource: (id: number) => request<void>(`/sources/${id}`, { method: 'DELETE' }),
  pollSource: (id: number) => request<PollResult>(`/sources/${id}/poll`, { method: 'POST' }),

  getQueries: (sourceId: number) => request<SearchQuery[]>(`/sources/${sourceId}/queries`),
  createQuery: (sourceId: number, body: CreateSearchQueryRequest) =>
    request<SearchQuery>(`/sources/${sourceId}/queries`, json('POST', body)),
  deleteQuery: (sourceId: number, queryId: number) =>
    request<void>(`/sources/${sourceId}/queries/${queryId}`, { method: 'DELETE' }),
};
