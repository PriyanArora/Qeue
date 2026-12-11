import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { TOKEN_KEY } from '@/lib/api';
import { attendee, renderApp } from '@/test/app';
import { mockApi } from '@/test/fetch';

const CURRENT = 'MyCurrentPassword1!';
const NEW_PASSWORD = 'BrandNewPassword7!';

async function changePassword(current: string) {
  const user = userEvent.setup();
  renderApp('/account/password', attendee);
  await user.type(await screen.findByLabelText('Current password'), current);
  await user.type(screen.getByLabelText('New password'), NEW_PASSWORD);
  await user.click(screen.getByRole('button', { name: 'Change password' }));
}

describe('change password', () => {
  it('changePasswordShowsWrongPasswordAndStaysSignedIn (AUTH35)', async () => {
    mockApi({
      'POST /api/auth/password/change': () => ({
        status: 400,
        body: { title: 'Bad Request', status: 400, detail: 'Wrong password.' },
      }),
    });

    await changePassword('NotMyPassword15!');

    expect(await screen.findByText('Wrong password.')).toBeInTheDocument();
    expect(localStorage.getItem(TOKEN_KEY)).not.toBeNull();
    expect(within(screen.getByRole('banner')).getByRole('button', { name: new RegExp(attendee.displayName) }))
      .toBeInTheDocument();
  });

  it('changePasswordConfirmsSuccess (AUTH35)', async () => {
    let sent: unknown;
    mockApi({
      'POST /api/auth/password/change': (body) => {
        sent = body;
        return { status: 204 };
      },
    });

    await changePassword(CURRENT);

    expect(await screen.findByText('Password changed.')).toBeInTheDocument();
    expect(sent).toEqual({ currentPassword: CURRENT, newPassword: NEW_PASSWORD });
    expect(screen.getByLabelText('Current password')).toHaveValue('');
  });
});
