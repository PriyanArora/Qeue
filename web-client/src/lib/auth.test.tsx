import { act, screen, within } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { TOKEN_KEY } from '@/lib/api';
import type { User } from '@/lib/types';
import { attendee, pageOf, renderApp } from '@/test/app';
import { mockApi } from '@/test/fetch';

const otherAttendee: User = { ...attendee, userId: 'u-other', email: 'bea@qeue.local', displayName: 'Bea Attendee' };

/** What the browser does in this tab after another tab writes the token. */
function storageChangedInAnotherTab(token: string | null) {
  if (token) {
    localStorage.setItem(TOKEN_KEY, token);
  } else {
    localStorage.removeItem(TOKEN_KEY);
  }

  window.dispatchEvent(new StorageEvent('storage', { key: TOKEN_KEY, newValue: token }));
}

describe('session across tabs', () => {
  it('signOutInOneTabSignsOutOthers (WEB10)', async () => {
    mockApi({ 'GET /api/events?page=0': () => ({ body: pageOf([]) }) });
    renderApp('/events', attendee);
    const header = await screen.findByRole('banner');
    expect(await within(header).findByRole('button', { name: new RegExp(attendee.displayName) })).toBeInTheDocument();

    act(() => storageChangedInAnotherTab(null));

    expect(await within(header).findByRole('link', { name: 'Sign in' })).toBeInTheDocument();
  });

  it('signInAsAnotherUserInOneTabSwitchesOthers (WEB10)', async () => {
    mockApi({ 'GET /api/events?page=0': () => ({ body: pageOf([]) }) });
    renderApp('/events', attendee);
    const header = await screen.findByRole('banner');
    expect(await within(header).findByRole('button', { name: new RegExp(attendee.displayName) })).toBeInTheDocument();

    mockApi({ 'GET /api/auth/me': () => ({ body: otherAttendee }) });
    act(() => storageChangedInAnotherTab('jwt-other'));

    expect(await within(header).findByRole('button', { name: new RegExp(otherAttendee.displayName) })).toBeInTheDocument();
  });
});
