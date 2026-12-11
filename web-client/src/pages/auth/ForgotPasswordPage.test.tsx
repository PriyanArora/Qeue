import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { renderApp } from '@/test/app';
import { mockApi } from '@/test/fetch';

describe('forgot password', () => {
  it('loginLinksToForgotPassword (AUTH32)', async () => {
    const user = userEvent.setup();
    const router = renderApp('/login');

    await user.click(await screen.findByRole('link', { name: 'Forgot password?' }));

    expect(router.state.location.pathname).toBe('/forgot-password');
  });

  it('forgotFormAnswersNeutrally (AUTH32)', async () => {
    let sent: unknown;
    mockApi({
      'POST /api/auth/password/forgot': (body) => {
        sent = body;
        return { status: 202 };
      },
    });
    const user = userEvent.setup();
    renderApp('/forgot-password');

    await user.type(await screen.findByLabelText('Email'), 'anyone@example.com');
    await user.click(screen.getByRole('button', { name: 'Send reset link' }));

    expect(await screen.findByText('If an account uses this email, a reset link is on its way.')).toBeInTheDocument();
    expect(sent).toEqual({ email: 'anyone@example.com' });
  });
});
