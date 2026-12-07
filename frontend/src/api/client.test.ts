import { afterEach, describe, expect, it, vi } from 'vitest';
import { mockApi } from '../test/mockApi';
import { ApiError, api, jobsQueryString } from './client';

afterEach(() => vi.unstubAllGlobals());

describe('API client', () => {
  it('builds the jobs query string from a filter', () => {
    expect(jobsQueryString({ since: '5m', q: ' kotlin ', page: 0, size: 20 })).toBe(
      'since=5m&q=kotlin&page=0&size=20',
    );
    expect(
      jobsQueryString({ since: 'all', q: '', applied: false, sourceIds: [1, 2], page: 2, size: 10 }),
    ).toBe('applied=false&sourceId=1&sourceId=2&page=2&size=10');
  });

  it('returns parsed JSON and sends JSON bodies', async () => {
    const { calls } = mockApi({ 'PATCH /api/jobs/7/applied': () => ({ body: { id: 7, applied: true } }) });

    const result = await api.markApplied(7, { applied: true });

    expect(result).toEqual({ id: 7, applied: true });
    expect(calls[0]).toMatchObject({ method: 'PATCH', path: '/api/jobs/7/applied', body: { applied: true } });
  });

  it('returns undefined for 204 No Content', async () => {
    mockApi({ 'DELETE /api/sources/1/queries/3': () => ({ status: 204 }) });
    await expect(api.deleteQuery(1, 3)).resolves.toBeUndefined();
  });

  it('turns an ErrorResponse into an ApiError with field errors', async () => {
    mockApi({
      'GET /api/jobs': () => ({
        status: 400,
        body: {
          code: 'VALIDATION_FAILED',
          message: 'Request validation failed',
          fieldErrors: [{ field: 'since', message: 'bad' }],
        },
      }),
    });

    const error = await api.getJobs({ since: '5m', q: '', page: 0, size: 20 }).catch((e: unknown) => e);

    expect(error).toBeInstanceOf(ApiError);
    const apiError = error as ApiError;
    expect(apiError.status).toBe(400);
    expect(apiError.code).toBe('VALIDATION_FAILED');
    expect(apiError.fieldError('since')).toBe('bad');
  });

  it('reports non-JSON errors and network failures as ApiError', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn(async () => new Response('<html>oops</html>', { status: 502 })),
    );
    await expect(api.getStats()).rejects.toMatchObject({ status: 502, code: 'HTTP_ERROR' });

    vi.stubGlobal(
      'fetch',
      vi.fn(async () => Promise.reject(new TypeError('Failed to fetch'))),
    );
    await expect(api.getStats()).rejects.toMatchObject({ status: 0, code: 'NETWORK_ERROR' });
  });
});
