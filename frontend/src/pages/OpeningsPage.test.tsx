import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { job, mockApi, page, stats } from '../test/mockApi';
import { renderApp } from '../test/render';

afterEach(() => {
  vi.unstubAllGlobals();
  vi.useRealTimers();
});

describe('New openings page', () => {
  it('lists jobs from the API with stats counts on the time filters', async () => {
    mockApi({
      'GET /api/jobs': () => ({
        body: page([job(1), job(2, { title: 'Java Engineer', company: 'Globex' })]),
      }),
      'GET /api/stats': () => ({ body: stats }),
    });
    renderApp('/');

    expect(await screen.findByRole('link', { name: 'Kotlin Developer 1' })).toHaveAttribute(
      'href',
      'https://example.com/jobs/1',
    );
    expect(screen.getByText('Java Engineer')).toBeInTheDocument();
    expect(screen.getByText(/2 jobs/)).toBeInTheDocument();
    expect(await screen.findByRole('button', { name: /5 min\s*4/ })).toBeInTheDocument();
  });

  it('shows the empty state when nothing was found', async () => {
    mockApi({ 'GET /api/jobs': () => ({ body: page([]) }), 'GET /api/stats': () => ({ body: stats }) });
    renderApp('/');
    expect(await screen.findByText('No openings yet')).toBeInTheDocument();
  });

  it('shows an error with a retry button', async () => {
    let fail = true;
    mockApi({
      'GET /api/jobs': () =>
        fail
          ? {
              status: 500,
              body: { code: 'INTERNAL_ERROR', message: 'An unexpected error occurred', fieldErrors: [] },
            }
          : { body: page([job(1)]) },
      'GET /api/stats': () => ({ body: stats }),
    });
    renderApp('/');

    expect(await screen.findByRole('alert')).toHaveTextContent('An unexpected error occurred');
    fail = false;
    await userEvent.click(screen.getByRole('button', { name: 'Try again' }));
    expect(await screen.findByText('Kotlin Developer 1')).toBeInTheDocument();
  });

  it('time filter buttons change the request', async () => {
    const { calls } = mockApi({
      'GET /api/jobs': () => ({ body: page([job(1)]) }),
      'GET /api/stats': () => ({ body: stats }),
    });
    renderApp('/');
    await screen.findByText('Kotlin Developer 1');

    await userEvent.click(screen.getByRole('button', { name: /Last 1 min/ }));
    await waitFor(() => expect(calls.some((c) => c.path.includes('since=1m'))).toBe(true));
    expect(screen.getByRole('button', { name: /Last 1 min/ })).toHaveAttribute('aria-pressed', 'true');

    await userEvent.click(screen.getByRole('button', { name: /10 min/ }));
    await waitFor(() => expect(calls.some((c) => c.path.includes('since=10m'))).toBe(true));
  });

  it('reads the time window from the URL', async () => {
    const { calls } = mockApi({
      'GET /api/jobs': () => ({ body: page([job(1)]) }),
      'GET /api/stats': () => ({ body: stats }),
    });
    renderApp('/?since=5m');
    await screen.findByText('Kotlin Developer 1');
    expect(calls.find((c) => c.path.startsWith('/api/jobs'))?.path).toContain('since=5m');
  });

  it('searches 300 ms after typing stops', async () => {
    const { calls } = mockApi({
      'GET /api/jobs': () => ({ body: page([job(1)]) }),
      'GET /api/stats': () => ({ body: stats }),
    });
    renderApp('/');
    await screen.findByText('Kotlin Developer 1');

    fireEvent.change(screen.getByRole('searchbox'), { target: { value: 'java' } });
    expect(calls.some((c) => c.path.includes('q=java'))).toBe(false);
    await waitFor(() => expect(calls.some((c) => c.path.includes('q=java'))).toBe(true), { timeout: 2000 });
  });

  it('marks a job as applied right away and keeps it after the server confirms', async () => {
    let applied = false;
    const { calls } = mockApi({
      'GET /api/jobs': () => ({ body: page([job(1, { applied })]) }),
      'GET /api/stats': () => ({ body: stats }),
      'PATCH /api/jobs/1/applied': () => {
        applied = true;
        return { body: job(1, { applied: true, appliedAt: new Date().toISOString() }) };
      },
    });
    renderApp('/');
    const card = (await screen.findByText('Kotlin Developer 1')).closest('li')!;

    await userEvent.click(within(card).getByRole('button', { name: /Mark .* as applied/ }));

    expect(await within(card).findByRole('button', { name: /Unmark/ })).toHaveAttribute(
      'aria-pressed',
      'true',
    );
    await waitFor(() => expect(calls.find((c) => c.method === 'PATCH')?.body).toEqual({ applied: true }));
    // after the refetch that follows the mutation, it is still applied
    await waitFor(() =>
      expect(calls.filter((c) => c.path.startsWith('/api/jobs?')).length).toBeGreaterThan(1),
    );
    expect(within(card).getByRole('button', { name: /Unmark/ })).toHaveAttribute('aria-pressed', 'true');
  });

  it('rolls the applied toggle back when the request fails', async () => {
    mockApi({
      'GET /api/jobs': () => ({ body: page([job(1)]) }),
      'GET /api/stats': () => ({ body: stats }),
      'PATCH /api/jobs/1/applied': () => ({
        status: 500,
        body: { code: 'INTERNAL_ERROR', message: 'Could not save', fieldErrors: [] },
      }),
    });
    renderApp('/');
    const card = (await screen.findByText('Kotlin Developer 1')).closest('li')!;

    await userEvent.click(within(card).getByRole('button', { name: /Mark .* as applied/ }));

    expect(await screen.findByRole('alert')).toHaveTextContent('Could not save');
    await waitFor(() =>
      expect(within(card).getByRole('button', { name: /Mark .* as applied/ })).toHaveAttribute(
        'aria-pressed',
        'false',
      ),
    );
  });
});
