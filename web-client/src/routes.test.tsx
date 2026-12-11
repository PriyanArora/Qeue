import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { event, pageOf, renderApp } from '@/test/app';
import { mockApi } from '@/test/fetch';

const MAIN_ID = 'content';

describe('routes', () => {
  it('unknownPathShowsNotFoundAtSameAddress (WEB4)', async () => {
    const router = renderApp('/no-such-page');

    expect(await screen.findByText('Page not found')).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/no-such-page');
  });

  it('routeChangeFocusesMain (WEB12)', async () => {
    mockApi({ 'GET /api/events?page=0': () => ({ body: pageOf([event]) }) });
    const user = userEvent.setup();
    renderApp('/events');

    await user.click(await within(screen.getByRole('banner')).findByRole('link', { name: 'Sign in' }));

    const loginMain = await screen.findByRole('main');
    await waitFor(() => expect(loginMain).toHaveFocus());
    expect(loginMain).toHaveAttribute('id', MAIN_ID);
  });

  it('skipLinkReachesMain (WEB12)', async () => {
    const user = userEvent.setup();
    renderApp('/no-such-page');
    await screen.findByText('Page not found');

    await user.tab();

    const skipLink = screen.getByRole('link', { name: 'Skip to content' });
    expect(skipLink).toHaveFocus();
    expect(skipLink).toHaveAttribute('href', `#${MAIN_ID}`);
    const main = screen.getByRole('main');
    expect(main).toHaveAttribute('id', MAIN_ID);
    expect(main).toHaveAttribute('tabindex', '-1');
  });

  it('searchChangeKeepsFocus (WEB12)', async () => {
    mockApi({ 'GET /api/events?page=0': () => ({ body: pageOf([event]) }) });
    const user = userEvent.setup();
    const router = renderApp('/events');

    const search = await screen.findByLabelText('Search events');
    await user.type(search, 'spr');

    expect(router.state.location.search).toContain('q=spr');
    expect(search).toHaveFocus();
  });

  it('firstPageKeepsFocusOnBody (WEB12)', async () => {
    renderApp('/no-such-page');

    expect(await screen.findByText('Page not found')).toBeInTheDocument();
    expect(document.body).toHaveFocus();
  });
});
