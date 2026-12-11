import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { renderApp } from '@/test/app';
import { mockApi } from '@/test/fetch';

describe('signup', () => {
  it("shows the server's password error on the password field (AUTH12)", async () => {
    mockApi({
      'POST /api/auth/register': () => ({
        status: 400,
        body: {
          title: 'Bad Request',
          status: 400,
          detail: 'Validation failed',
          fields: { password: 'Password is too common' },
        },
      }),
    });
    const user = userEvent.setup();
    renderApp('/signup');

    await user.type(await screen.findByLabelText('Full name'), 'Jane Doe');
    await user.type(screen.getByLabelText('Email'), 'jane@example.com');
    await user.type(screen.getByLabelText('Password'), 'GOOGLE123GOOGLE');
    await user.click(screen.getByRole('button', { name: 'Create account' }));

    expect(await screen.findByText('Password is too common')).toBeInTheDocument();
  });
});
