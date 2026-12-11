import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { renderApp } from '@/test/app';

// A chunk removed by a deploy makes the route's lazy import fail.
vi.mock('@/pages/events/EventDetailPage', () => {
  throw new Error('chunk gone');
});

describe('route error page', () => {
  it('failedRouteShowsReload (ERR13)', async () => {
    const reload = vi.fn();
    vi.stubGlobal('location', { ...window.location, reload });
    const user = userEvent.setup();
    renderApp('/events/e1');

    expect(await screen.findByText('Something went wrong')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Reload' }));

    expect(reload).toHaveBeenCalledOnce();
  });
});
