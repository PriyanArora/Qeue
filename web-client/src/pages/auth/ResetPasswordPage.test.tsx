import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { renderApp } from '@/test/app';
import { mockApi } from '@/test/fetch';

const INVALID_LINK = 'This link is invalid or has expired.';
const NEW_PASSWORD = 'BrandNewPassword7!';

describe('reset password', () => {
  it('resetPagePostsTokenAndNewPassword (AUTH33)', async () => {
    const sent: unknown[] = [];
    mockApi({
      'POST /api/auth/password/reset': (body) => {
        sent.push(body);
        return { status: 204 };
      },
    });
    const user = userEvent.setup();
    renderApp('/reset#token=reset-token');

    const password = await screen.findByLabelText('New password');
    expect(sent).toEqual([]);

    await user.type(password, NEW_PASSWORD);
    await user.click(screen.getByRole('button', { name: 'Set new password' }));

    expect(await screen.findByRole('heading', { name: 'Password changed' })).toBeInTheDocument();
    expect(sent).toEqual([{ token: 'reset-token', password: NEW_PASSWORD }]);
    expect(screen.queryByRole('button', { name: 'Set new password' })).not.toBeInTheDocument();
  });

  it('resetPageWithoutTokenShowsInvalidLink (AUTH33)', async () => {
    renderApp('/reset');

    expect(await screen.findByText(INVALID_LINK)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Set new password' })).not.toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Get a new link' })).toHaveAttribute('href', '/forgot-password');
  });

  it('resetPageShowsPasswordFieldError (AUTH34)', async () => {
    const tooCommon = 'Password is too common';
    mockApi({
      'POST /api/auth/password/reset': () => ({
        status: 400,
        body: { title: 'Bad Request', status: 400, detail: 'Validation failed', fields: { password: tooCommon } },
      }),
    });
    const user = userEvent.setup();
    renderApp('/reset#token=reset-token');

    await user.type(await screen.findByLabelText('New password'), 'passwordpassword');
    await user.click(screen.getByRole('button', { name: 'Set new password' }));

    expect(await screen.findByText(tooCommon)).toBeInTheDocument();
    expect(screen.getByLabelText('New password')).toHaveAttribute('aria-invalid', 'true');
    expect(screen.getByRole('button', { name: 'Set new password' })).toBeEnabled();
  });
});
