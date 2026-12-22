import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { TOKEN_KEY } from '@/lib/api';
import { attendee, event, organizer, pageOf, renderApp } from '@/test/app';
import { mockApi } from '@/test/fetch';

const EXTERNAL_TARGETS: unknown[] = ['//evil.com', '/\\evil.com', 'https://evil.com/x', '\\\\evil.com', '/\t/evil.com', {}];
// The one answer to every refused login, so it never says which emails exist.
const REFUSED = 'Invalid email or password, or the email is not confirmed yet';

async function signIn(password: string, entry: Parameters<typeof renderApp>[0] = '/login', email = attendee.email) {
  const user = userEvent.setup();
  const router = renderApp(entry);
  await user.type(await screen.findByLabelText('Email'), email);
  await user.type(screen.getByLabelText('Password'), password);
  await user.click(screen.getByRole('button', { name: 'Sign in' }));
  return router;
}

function attendeeLogin() {
  return { body: { ...attendee, tokenType: 'Bearer', accessToken: 'jwt', expiresAt: '2026-12-31T00:00:00Z' } };
}

describe('login', () => {
  it('takes an attendee to Browse events after a successful sign-in', async () => {
    let sent: unknown;
    mockApi({
      'POST /api/auth/login': (body) => {
        sent = body;
        return { body: { ...attendee, tokenType: 'Bearer', accessToken: 'jwt', expiresAt: '2026-12-31T00:00:00Z' } };
      },
      'GET /api/events?page=0': () => ({ body: pageOf([]) }),
    });

    await signIn('correct-horse');

    expect(await screen.findByRole('heading', { name: 'Browse events' })).toBeInTheDocument();
    expect(document.title).toBe('Browse events | qeue');
    expect(localStorage.getItem(TOKEN_KEY)).toBe('jwt');
    expect(sent).toEqual({ email: attendee.email, password: 'correct-horse' });
  });

  it('shows the server message and stays on the form for a bad password', async () => {
    mockApi({
      'POST /api/auth/login': () => ({
        status: 401,
        body: { title: 'Unauthorized', status: 401, detail: REFUSED },
      }),
    });

    await signIn('wrong');

    expect(await screen.findByText(REFUSED)).toBeInTheDocument();
    await waitFor(() => expect(screen.getByRole('button', { name: 'Sign in' })).toBeEnabled());
    expect(document.title).toBe('Sign in | qeue');
    expect(localStorage.getItem(TOKEN_KEY)).toBeNull();
  });

  it('tells the user to wait when sign-in is rate limited (ERR10)', async () => {
    mockApi({ 'POST /api/auth/login': () => ({ status: 429 }) });

    await signIn('correct-horse');

    expect(await screen.findByText('Too many attempts. Wait a minute and try again.')).toBeInTheDocument();
    await waitFor(() => expect(screen.getByRole('button', { name: 'Sign in' })).toBeEnabled());
  });

  it.each(EXTERNAL_TARGETS)('loginIgnoresExternalRedirect %o (WEB4)', async (from) => {
    mockApi({ 'POST /api/auth/login': attendeeLogin, 'GET /api/events?page=0': () => ({ body: pageOf([]) }) });

    const router = await signIn('correct-horse', { pathname: '/login', state: { from } });

    expect(await screen.findByRole('heading', { name: 'Browse events' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/events');
  });

  it('loginReturnsToSameOriginPage (WEB4)', async () => {
    mockApi({
      'POST /api/auth/login': attendeeLogin,
      [`GET /api/events/${event.id}`]: () => ({ body: event }),
      [`GET /api/events/${event.id}/registration-types`]: () => ({ body: [] }),
      [`GET /api/events/${event.id}/registration-questions`]: () => ({ body: [] }),
    });

    const router = await signIn('correct-horse', { pathname: '/login', state: { from: `/events/${event.id}/register` } });

    await waitFor(() => expect(router.state.location.pathname).toBe(`/events/${event.id}/register`));
  });

  it('attendeeOnlyRouteRedirectsOrganizerHome (WEB4)', async () => {
    mockApi({
      'POST /api/auth/login': () => ({
        body: { ...organizer, tokenType: 'Bearer', accessToken: 'jwt', expiresAt: '2026-12-31T00:00:00Z' },
      }),
      'GET /api/organizer/events?size=100&page=0': () => ({ body: pageOf([]) }),
    });

    // An anonymous visit to the attendee-only register page redirects here, remembering that page.
    await signIn('correct-horse', `/events/${event.id}/register`, organizer.email);

    await waitFor(() => expect(document.title).toBe('Organizer dashboard | qeue'));
    expect(screen.queryByText("You don't have access")).not.toBeInTheDocument();
  });

  it('unverifiedLoginOffersResend (AUTH28)', async () => {
    mockApi({
      'POST /api/auth/login': () => ({
        status: 401,
        body: { title: 'Unauthorized', status: 401, detail: REFUSED },
      }),
    });
    const user = userEvent.setup();

    await signIn('correct-horse');

    expect(await screen.findByText(REFUSED)).toBeInTheDocument();
    await user.click(screen.getByRole('link', { name: 'Resend the link' }));
    expect(await screen.findByRole('heading', { name: 'Check your email' })).toBeInTheDocument();
    expect(screen.getByLabelText('Email')).toHaveValue(attendee.email);
    expect(localStorage.getItem(TOKEN_KEY)).toBeNull();
  });
});
