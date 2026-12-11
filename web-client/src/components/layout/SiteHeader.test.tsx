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

  it('accountMenuOpensAndShowsSignOut (ERR13)', async () => {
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

  it('attendeeSeesNoOrganizerLinks (WEB9)', async () => {
    mockApi({ 'GET /api/events?page=0': () => ({ body: pageOf([]) }) });
    const user = userEvent.setup();
    renderApp('/events', attendee);

    const header = await screen.findByRole('banner');
    expect(await within(header).findByRole('link', { name: 'My tickets' })).toBeInTheDocument();
    await user.click(within(header).getByRole('button', { name: 'Open menu' }));
    expect(await screen.findByRole('dialog', { name: 'Menu' })).toBeInTheDocument();

    expect(document.querySelectorAll('a[href^="/organizer"]')).toHaveLength(0);
  });

  it('signedInFooterOffersNoSignIn (WEB9)', async () => {
    mockApi({ 'GET /api/events?page=0': () => ({ body: pageOf([]) }) });
    renderApp('/events', attendee);

    const footer = await screen.findByRole('contentinfo');
    expect(await within(footer).findByRole('link', { name: 'My tickets' })).toBeInTheDocument();
    expect(within(footer).queryByRole('link', { name: 'Sign in' })).not.toBeInTheDocument();
    expect(within(footer).queryByRole('link', { name: 'Get started' })).not.toBeInTheDocument();
  });

  it('accountMenuOffersChangePassword (AUTH35)', async () => {
    mockApi({ 'GET /api/events?page=0': () => ({ body: pageOf([]) }) });
    const user = userEvent.setup();
    const router = renderApp('/events', attendee);

    await user.click(await within(await screen.findByRole('banner')).findByRole('button', { name: new RegExp(attendee.displayName) }));
    await user.click(await screen.findByRole('menuitem', { name: 'Change password' }));

    expect(router.state.location.pathname).toBe('/account/password');
    await user.click(within(screen.getByRole('banner')).getByRole('button', { name: 'Open menu' }));
    expect(within(await screen.findByRole('dialog', { name: 'Menu' })).getByRole('link', { name: 'Change password' }))
      .toHaveAttribute('href', '/account/password');
  });
});
