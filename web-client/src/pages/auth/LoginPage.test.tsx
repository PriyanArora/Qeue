import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { TOKEN_KEY } from '@/lib/api';
import { attendee, event, organizer, renderApp } from '@/test/app';
import { mockApi } from '@/test/fetch';

async function signIn(password: string, path = '/login', email = attendee.email) {
  const user = userEvent.setup();
  renderApp(path);
  await user.type(await screen.findByLabelText('Email'), email);
  await user.type(screen.getByLabelText('Password'), password);
  await user.click(screen.getByRole('button', { name: 'Sign in' }));
}

describe('login', () => {
  it('takes an attendee to Browse events after a successful sign-in', async () => {
    let sent: unknown;
    mockApi({
      'POST /api/auth/login': (body) => {
        sent = body;
        return { body: { ...attendee, tokenType: 'Bearer', accessToken: 'jwt', expiresAt: '2026-12-31T00:00:00Z' } };
      },
      'GET /api/events': () => ({ body: [] }),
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
        body: { title: 'Unauthorized', status: 401, detail: 'Invalid email or password.' },
      }),
    });

    await signIn('wrong');

    expect(await screen.findByText('Invalid email or password.')).toBeInTheDocument();
    await waitFor(() => expect(screen.getByRole('button', { name: 'Sign in' })).toBeEnabled());
    expect(document.title).toBe('Sign in | qeue');
    expect(localStorage.getItem(TOKEN_KEY)).toBeNull();
  });

  it('tells the user to wait when sign-in is rate limited (ERR-10)', async () => {
    mockApi({ 'POST /api/auth/login': () => ({ status: 429 }) });

    await signIn('correct-horse');

    expect(await screen.findByText('Too many attempts. Wait a minute and try again.')).toBeInTheDocument();
    await waitFor(() => expect(screen.getByRole('button', { name: 'Sign in' })).toBeEnabled());
  });

  it('sends an organizer to the dashboard, not a forbidden attendee page they were redirected from', async () => {
    mockApi({
      'POST /api/auth/login': () => ({
        body: { ...organizer, tokenType: 'Bearer', accessToken: 'jwt', expiresAt: '2026-12-31T00:00:00Z' },
      }),
      'GET /api/organizer/events': () => ({ body: [] }),
    });

    // An anonymous visit to the attendee-only register page redirects here, remembering that page.
    await signIn('correct-horse', `/events/${event.id}/register`, organizer.email);

    await waitFor(() => expect(document.title).toBe('Organizer dashboard | qeue'));
    expect(screen.queryByText("You don't have access")).not.toBeInTheDocument();
  });
});
