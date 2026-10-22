import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { attendee, mockApi, renderApp } from '../../test/app';

afterEach(() => vi.unstubAllGlobals());

async function signIn(password: string) {
  const user = userEvent.setup();
  renderApp('/login');
  await user.type(await screen.findByLabelText('Email'), attendee.email);
  await user.type(screen.getByLabelText('Password'), password);
  await user.click(screen.getByRole('button', { name: 'Sign in' }));
}

describe('login', () => {
  it('takes an attendee to Browse events after a successful sign-in', async () => {
    mockApi({
      'POST /api/auth/login': (body) => {
        expect(body).toEqual({ email: attendee.email, password: 'correct-horse' });
        return { body: { ...attendee, tokenType: 'Bearer', accessToken: 'jwt', expiresAt: '2026-12-31T00:00:00Z' } };
      },
      'GET /api/events': () => ({ body: [] }),
    });

    await signIn('correct-horse');

    expect(await screen.findByRole('heading', { name: 'Browse events' })).toBeInTheDocument();
    expect(document.title).toBe('Browse events | qeue');
    expect(localStorage.getItem('qeue.token')).toBe('jwt');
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
    expect(localStorage.getItem('qeue.token')).toBeNull();
  });
});
