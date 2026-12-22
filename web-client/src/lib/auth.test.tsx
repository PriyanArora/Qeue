import { act, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { TOKEN_KEY } from '@/lib/api';
import type { Registration, User } from '@/lib/types';
import { attendee, event, pageOf, renderApp } from '@/test/app';
import { mockApi } from '@/test/fetch';

const otherAttendee: User = { ...attendee, userId: 'u-other', email: 'bea@qeue.local', displayName: 'Bea Attendee' };

const SESSION_CHECK = 'GET /api/auth/me';
const OUTAGE = 'The service is unavailable. Try again shortly.';
const outageReply = { status: 503, body: { title: 'Service Unavailable', status: 503, detail: OUTAGE } };

function registrationFor(owner: User, eventTitle: string): Registration {
  return {
    registrationId: `r-${owner.userId}`,
    eventId: event.id,
    eventTitle,
    startsAt: event.startsAt,
    timezone: event.timezone,
    attendeeId: owner.userId,
    attendeeEmail: owner.email,
    attendeeDisplayNameSnapshot: owner.displayName,
    status: 'CONFIRMED',
    checkInStatus: 'NOT_CHECKED_IN',
    createdAt: '2026-01-01T00:00:00Z',
    answers: [],
  };
}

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

  it('signInAsAnotherUserInOneTabReplacesTheOpenPage (WEB10)', async () => {
    const adasEvent = 'Ada only summit';
    const beasEvent = 'Bea only summit';
    mockApi({ 'GET /api/me/registrations?page=0': () => ({ body: pageOf([registrationFor(attendee, adasEvent)]) }) });
    renderApp('/my/registrations', attendee);
    expect(await screen.findByText(adasEvent)).toBeInTheDocument();

    mockApi({
      [SESSION_CHECK]: () => ({ body: otherAttendee }),
      'GET /api/me/registrations?page=0': () => ({ body: pageOf([registrationFor(otherAttendee, beasEvent)]) }),
    });
    act(() => storageChangedInAnotherTab('jwt-other'));

    expect(await screen.findByText(beasEvent)).toBeInTheDocument();
    expect(screen.queryByText(adasEvent)).not.toBeInTheDocument();
  });
});

describe('session check at start', () => {
  it('failedSessionCheckOnGuardedPageOffersRetry (WEB17)', async () => {
    const user = userEvent.setup();
    const router = renderApp('/my/registrations', attendee);
    mockApi({ [SESSION_CHECK]: () => outageReply });

    expect(await screen.findByText(OUTAGE)).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/my/registrations');
    expect(screen.queryByRole('link', { name: 'Sign in' })).not.toBeInTheDocument();
    expect(localStorage.getItem(TOKEN_KEY)).toBe('test-token');

    mockApi({
      [SESSION_CHECK]: () => ({ body: attendee }),
      'GET /api/me/registrations?page=0': () => ({ body: pageOf([registrationFor(attendee, event.title)]) }),
    });
    await user.click(screen.getByRole('button', { name: 'Retry' }));

    expect(await screen.findByText(event.title)).toBeInTheDocument();
    expect(screen.queryByText(OUTAGE)).not.toBeInTheDocument();
  });

  it('failedSessionCheckKeepsPublicPageReadable (WEB17)', async () => {
    mockApi({ 'GET /api/events?page=0': () => ({ body: pageOf([event]) }) });
    const eventCard = { name: new RegExp(event.title) };
    const user = userEvent.setup();
    renderApp('/events', attendee);
    mockApi({ [SESSION_CHECK]: () => outageReply });

    expect(await screen.findByText(OUTAGE)).toBeInTheDocument();
    expect(await screen.findByRole('link', eventCard)).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Sign in' })).not.toBeInTheDocument();

    mockApi({ [SESSION_CHECK]: () => ({ body: attendee }) });
    await user.click(screen.getByRole('button', { name: 'Retry' }));

    const header = screen.getByRole('banner');
    expect(await within(header).findByRole('button', { name: new RegExp(attendee.displayName) })).toBeInTheDocument();
    expect(screen.getByRole('link', eventCard)).toBeInTheDocument();
    expect(screen.queryByText(OUTAGE)).not.toBeInTheDocument();
  });

  it('replacedSessionCheckShowsNoError (WEB17)', async () => {
    let failFirstCheck = () => {};

    const firstCheck = new Promise<typeof outageReply>((resolve) => {
      failFirstCheck = () => resolve(outageReply);
    });
    let checks = 0;
    mockApi({ 'GET /api/events?page=0': () => ({ body: pageOf([]) }) });
    renderApp('/events', attendee);
    mockApi({
      [SESSION_CHECK]: () => {
        checks += 1;
        return checks === 1 ? firstCheck : { body: otherAttendee };
      },
    });
    await waitFor(() => expect(checks).toBe(1));

    act(() => storageChangedInAnotherTab('jwt-other'));
    const accountMenu = { name: new RegExp(otherAttendee.displayName) };
    expect(await screen.findByRole('button', accountMenu)).toBeInTheDocument();

    await act(async () => {
      failFirstCheck();
      await new Promise((resolve) => setTimeout(resolve, 0));
    });

    expect(screen.getByRole('button', accountMenu)).toBeInTheDocument();
    expect(screen.queryByText(OUTAGE)).not.toBeInTheDocument();
  });

  it('rejectedTokenMeansSignedOut (WEB17)', async () => {
    mockApi({ 'GET /api/events?page=0': () => ({ body: pageOf([]) }) });
    renderApp('/events', attendee);
    mockApi({ [SESSION_CHECK]: () => ({ status: 401 }) });

    await waitFor(() => expect(localStorage.getItem(TOKEN_KEY)).toBeNull());
    expect(await within(screen.getByRole('banner')).findByRole('link', { name: 'Sign in' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Retry' })).not.toBeInTheDocument();
  });
});
