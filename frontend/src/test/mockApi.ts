import { vi } from 'vitest';

export interface MockCall {
  method: string;
  path: string;
  body: unknown;
}

type Handler = (call: MockCall) => { status?: number; body?: unknown } | undefined;

/**
 * Replaces global fetch with a router for "METHOD /api/path" keys (the path is matched without the
 * query string; handlers can read it from call.path). Unmatched calls return 404 with ErrorResponse.
 */
export function mockApi(routes: Record<string, Handler>) {
  const calls: MockCall[] = [];
  const fetchMock = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
    const url = String(input);
    const method = (init?.method ?? 'GET').toUpperCase();
    const body = typeof init?.body === 'string' ? JSON.parse(init.body) : undefined;
    const call = { method, path: url, body };
    calls.push(call);
    const handler = routes[`${method} ${url.split('?')[0]}`];
    const result = handler?.(call) ?? {
      status: 404,
      body: { code: 'NOT_FOUND', message: `No mock for ${method} ${url}`, fieldErrors: [] },
    };
    const status = result.status ?? 200;
    return new Response(status === 204 || result.body === undefined ? null : JSON.stringify(result.body), {
      status,
      headers: { 'Content-Type': 'application/json' },
    });
  });
  vi.stubGlobal('fetch', fetchMock);
  return { calls, fetchMock };
}

export const page = <T>(
  items: T[],
  extra: Partial<{ page: number; size: number; total: number; totalPages: number }> = {},
) => ({
  items,
  page: 0,
  size: 20,
  total: items.length,
  totalPages: items.length ? 1 : 0,
  ...extra,
});

const iso = (msAgo: number) => new Date(Date.now() - msAgo).toISOString();

export function job(id: number, overrides: Record<string, unknown> = {}) {
  return {
    id,
    source: { id: 1, name: 'Demo source', type: 'FAKE' },
    title: `Kotlin Developer ${id}`,
    company: 'Acme',
    location: 'Berlin',
    url: `https://example.com/jobs/${id}`,
    postedAt: null,
    discoveredAt: iso(3 * 60_000),
    applied: false,
    appliedAt: null,
    notes: null,
    ...overrides,
  };
}

export const stats = {
  newPostings: { lastMinute: 1, last5Minutes: 4, last10Minutes: 9 },
  totalApplied: 0,
  sources: [{ sourceId: 1, name: 'Demo source', type: 'FAKE', totalPostings: 12, applied: 0 }],
};

export const source = {
  id: 1,
  name: 'Demo source',
  type: 'FAKE',
  enabled: true,
  pollIntervalSeconds: 60,
  createdAt: iso(3_600_000),
  status: 'ACTIVE',
  statusReason: null,
  statusChangedAt: null,
};
