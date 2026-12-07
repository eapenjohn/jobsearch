import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { mockApi, page, stats } from './test/mockApi';
import { renderApp } from './test/render';

function renderAt(path: string) {
  return renderApp(path);
}

beforeEach(() => {
  mockApi({
    'GET /api/jobs': () => ({ body: page([]) }),
    'GET /api/stats': () => ({ body: stats }),
    'GET /api/applications': () => ({ body: page([]) }),
    'GET /api/sources': () => ({ body: [] }),
  });
});
afterEach(() => vi.unstubAllGlobals());

describe('app routes', () => {
  it.each([
    ['/', 'New openings'],
    ['/applied', 'Applied'],
    ['/sources', 'Sources'],
  ])('%s shows the %s page', (path, title) => {
    renderAt(path);
    expect(screen.getByRole('heading', { level: 1, name: title })).toBeInTheDocument();
  });

  it('shows a not-found page for unknown routes', () => {
    renderAt('/nope');
    expect(screen.getByRole('heading', { level: 1, name: 'Page not found' })).toBeInTheDocument();
  });

  it('marks only the current page as active in the navigation', () => {
    renderAt('/applied');
    const nav = screen.getByRole('navigation', { name: 'Main' });
    const current = nav.querySelectorAll('[aria-current="page"]');
    expect(current).toHaveLength(1);
    expect(current[0]).toHaveTextContent('Applied');
  });

  it('navigates between pages with the header links', async () => {
    const user = userEvent.setup();
    renderAt('/');

    await user.click(screen.getByRole('link', { name: 'Sources' }));
    expect(screen.getByRole('heading', { level: 1, name: 'Sources' })).toBeInTheDocument();

    await user.click(screen.getByRole('link', { name: 'New openings' }));
    expect(screen.getByRole('heading', { level: 1, name: 'New openings' })).toBeInTheDocument();
  });
});
