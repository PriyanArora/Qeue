import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { renderApp } from '@/test/app';
import { mockApi } from '@/test/fetch';

describe('signup', () => {
  it('shows the password byte-limit error on the password field', async () => {
    mockApi({
      'POST /api/auth/register': () => ({
        status: 400,
        body: {
          title: 'Bad Request',
          status: 400,
          detail: 'Validation failed',
          fields: { passwordWithinBcryptLimit: 'Password must be 72 bytes or fewer' },
        },
      }),
    });
    const user = userEvent.setup();
    renderApp('/signup');

    await user.type(await screen.findByLabelText('Full name'), 'Jane Doe');
    await user.type(screen.getByLabelText('Email'), 'jane@example.com');
    await user.type(screen.getByLabelText('Password'), 'é'.repeat(40));
    await user.click(screen.getByRole('button', { name: 'Create account' }));

    expect(await screen.findByText('Password must be 72 bytes or fewer')).toBeInTheDocument();
  });
});
