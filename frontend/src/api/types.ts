// Types matching the backend DTOs (backend/dto, see /v3/api-docs). Timestamps are ISO-8601 strings.

export type JobSourceType = 'LINKEDIN' | 'FAKE';
export type JobSourceStatus = 'ACTIVE' | 'NEEDS_LOGIN' | 'PAUSED_CHECKPOINT';

export interface JobSourceRef {
  id: number;
  name: string;
  type: JobSourceType;
}

export interface JobPosting {
  id: number;
  source: JobSourceRef;
  title: string;
  company: string | null;
  location: string | null;
  url: string;
  postedAt: string | null;
  discoveredAt: string;
  applied: boolean;
  appliedAt: string | null;
  notes: string | null;
}

export interface PageResponse<T> {
  items: T[];
  page: number;
  size: number;
  total: number;
  totalPages: number;
}

export interface JobSource {
  id: number;
  name: string;
  type: JobSourceType;
  enabled: boolean;
  pollIntervalSeconds: number;
  createdAt: string;
  status: JobSourceStatus;
  statusReason: string | null;
  statusChangedAt: string | null;
}

export interface SearchQuery {
  id: number;
  sourceId: number;
  keywords: string;
  location: string | null;
  remote: boolean;
  enabled: boolean;
  createdAt: string;
}

export interface Stats {
  newPostings: { lastMinute: number; last5Minutes: number; last10Minutes: number };
  totalApplied: number;
  sources: { sourceId: number; name: string; type: JobSourceType; totalPostings: number; applied: number }[];
}

export interface PollResult {
  sourceId: number;
  queries: number;
  fetched: number;
  saved: number;
  failedQueries: number;
  durationMillis: number;
  errors: string[];
}

export interface FieldError {
  field: string;
  message: string;
}

export interface ErrorResponse {
  code: string;
  message: string;
  fieldErrors: FieldError[];
}

export interface MarkAppliedRequest {
  applied: boolean;
  notes?: string;
}

export interface CreateJobSourceRequest {
  name: string;
  type: JobSourceType;
  enabled?: boolean;
  pollIntervalSeconds?: number;
}

export interface UpdateJobSourceRequest {
  name?: string;
  enabled?: boolean;
  pollIntervalSeconds?: number;
}

export interface CreateSearchQueryRequest {
  keywords: string;
  location?: string;
  remote?: boolean;
  enabled?: boolean;
}

/** Time windows offered in the UI; values are the backend's `since` syntax. */
export type SinceFilter = '1m' | '5m' | '10m' | '1h' | 'all';

export interface JobFilter {
  since: SinceFilter;
  q: string;
  applied?: boolean;
  sourceIds?: number[];
  page: number;
  size: number;
}
