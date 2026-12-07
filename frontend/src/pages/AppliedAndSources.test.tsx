import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { job, mockApi, page, source } from '../test/mockApi';
import { renderApp } from '../test/render';

afterEach(() => vi.unstubAllGlobals());

describe('Applied page', () => {
  it('lists applied jobs and can unmark one', async () => {
    const appliedAt = new Date(Date.now() - 2 * 3_600_000).toISOString();
    const { calls } = mockApi({
      'GET /api/applications': () => ({
        body: page([job(5, { applied: true, appliedAt, title: 'Lead Engineer' })]),
      }),
      'PATCH /api/jobs/5/applied': () => ({ body: job(5) }),
    });
    renderApp('/applied');

    const card = (await screen.findByText('Lead Engineer')).closest('li')!;
    expect(within(card).getByText(/Applied 2 hr/)).toBeInTheDocument();

    await userEvent.click(within(card).getByRole('button', { name: /Unmark/ }));
    await waitFor(() => expect(calls.find((c) => c.method === 'PATCH')?.body).toEqual({ applied: false }));
  });

  it('shows an empty state', async () => {
    mockApi({ 'GET /api/applications': () => ({ body: page([]) }) });
    renderApp('/applied');
    expect(await screen.findByText('Nothing applied yet')).toBeInTheDocument();
  });
});

describe('Sources page', () => {
  const routes = (
    queries: unknown[] = [
      {
        id: 3,
        sourceId: 1,
        keywords: 'kotlin',
        location: 'Berlin',
        remote: false,
        enabled: true,
        createdAt: new Date().toISOString(),
      },
    ],
  ) => ({
    'GET /api/sources': () => ({ body: [source] }),
    'GET /api/sources/1/queries': () => ({ body: queries }),
  });

  it('shows sources with their status and searches', async () => {
    mockApi(routes());
    renderApp('/sources');

    expect(await screen.findByRole('heading', { name: 'Demo source' })).toBeInTheDocument();
    expect(screen.getByText('Active')).toBeInTheDocument();
    expect(screen.getByText(/every 1 min/)).toBeInTheDocument();
    expect(await screen.findByText('kotlin')).toBeInTheDocument();
  });

  it('polls a source and shows the result', async () => {
    mockApi({
      ...routes(),
      'POST /api/sources/1/poll': () => ({
        body: {
          sourceId: 1,
          queries: 1,
          fetched: 3,
          saved: 2,
          failedQueries: 0,
          durationMillis: 5,
          errors: [],
        },
      }),
    });
    renderApp('/sources');

    await userEvent.click(await screen.findByRole('button', { name: 'Poll now' }));
    expect(await screen.findByText(/fetched 3, 2 new/)).toBeInTheDocument();
  });

  it('a paused source cannot be polled and shows why', async () => {
    mockApi({
      'GET /api/sources': () => ({
        body: [{ ...source, status: 'NEEDS_LOGIN', statusReason: 'LinkedIn showed a login page' }],
      }),
      'GET /api/sources/1/queries': () => ({ body: [] }),
    });
    renderApp('/sources');

    expect(await screen.findByText('Needs login')).toBeInTheDocument();
    expect(screen.getByText('LinkedIn showed a login page')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Poll now' })).toBeDisabled();
  });

  it('adds a search and shows field errors from the backend', async () => {
    let attempt = 0;
    const { calls } = mockApi({
      ...routes([]),
      'POST /api/sources/1/queries': () =>
        ++attempt === 1
          ? {
              status: 400,
              body: {
                code: 'VALIDATION_FAILED',
                message: 'Request validation failed',
                fieldErrors: [{ field: 'keywords', message: 'must not be blank' }],
              },
            }
          : {
              status: 201,
              body: {
                id: 9,
                sourceId: 1,
                keywords: 'backend',
                location: null,
                remote: true,
                enabled: true,
                createdAt: new Date().toISOString(),
              },
            },
    });
    renderApp('/sources');
    await screen.findByText('No searches yet.');

    await userEvent.click(screen.getByRole('button', { name: 'Add search' }));
    expect(await screen.findByText('must not be blank')).toBeInTheDocument();
    expect(screen.getByLabelText('Keywords')).toHaveAttribute('aria-invalid', 'true');

    await userEvent.type(screen.getByLabelText('Keywords'), 'backend');
    await userEvent.click(screen.getByLabelText('Remote'));
    await userEvent.click(screen.getByRole('button', { name: 'Add search' }));
    await waitFor(() =>
      expect(calls.filter((c) => c.method === 'POST').at(-1)?.body).toEqual({
        keywords: 'backend',
        remote: true,
      }),
    );
  });

  it('deletes a search', async () => {
    const { calls } = mockApi({ ...routes(), 'DELETE /api/sources/1/queries/3': () => ({ status: 204 }) });
    renderApp('/sources');

    await userEvent.click(await screen.findByRole('button', { name: 'Delete search kotlin' }));
    await waitFor(() =>
      expect(calls.some((c) => c.method === 'DELETE' && c.path === '/api/sources/1/queries/3')).toBe(true),
    );
  });
});
