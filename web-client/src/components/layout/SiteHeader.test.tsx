import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { TOKEN_KEY } from '@/lib/api';
import { attendee, pageOf, renderApp } from '@/test/app';
import { mockApi } from '@/test/fetch';

describe('site header', () => {
  it('marks the nav link of the current page as active', async () => {
    mockApi({ 'GET /api/events?page=0': () => ({ body: pageOf([]) }) });
    renderApp('/events');

    const link = within(await screen.findByRole('banner')).getByText('Browse events');
    expect(link).toHaveAttribute('data-active');
  });

  it('signs out from the account menu', async () => {
    mockApi({
      'GET /api/events?page=0': () => ({ body: pageOf([]) }),
      'GET /api/events?size=6': () => ({ body: pageOf([]) }),
    });
    const user = userEvent.setup();
    renderApp('/events', attendee);

    await user.click(await within(await screen.findByRole('banner')).findByRole('button', { name: new RegExp(attendee.displayName) }));
    await user.click(await screen.findByRole('menuitem', { name: 'Sign out' }));

    expect(await within(screen.getByRole('banner')).findByRole('link', { name: 'Sign in' })).toBeInTheDocument();
    expect(localStorage.getItem(TOKEN_KEY)).toBeNull();
  });
});
