import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { renderApp } from '@/test/app';
import { mockApi } from '@/test/fetch';

describe('check email', () => {
  it('resendFormAnswersNeutrally (AUTH30)', async () => {
    let sent: unknown;
    mockApi({
      'POST /api/auth/verify/resend': (body) => {
        sent = body;
        return { status: 202 };
      },
    });
    const user = userEvent.setup();
    renderApp('/check-email');

    await user.type(await screen.findByLabelText('Email'), 'anyone@example.com');
    await user.click(screen.getByRole('button', { name: 'Resend the link' }));

    expect(await screen.findByText('If that account needs it, a new link is on its way.')).toBeInTheDocument();
    expect(sent).toEqual({ email: 'anyone@example.com' });
  });
});
