import { act, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import type { Registration, User } from '@/lib/types';
import { attendee, event, pageOf, renderApp } from '@/test/app';
import { mockApi } from '@/test/fetch';

const registration: Registration = {
  registrationId: 'r1',
  eventId: event.id,
  eventTitle: event.title,
  startsAt: event.startsAt,
  timezone: event.timezone,
  attendeeId: attendee.userId,
  attendeeEmail: attendee.email,
  attendeeDisplayNameSnapshot: attendee.displayName,
  status: 'CONFIRMED',
  checkInStatus: 'NOT_CHECKED_IN',
  createdAt: '2026-01-01T00:00:00Z',
  answers: [],
};

const otherAttendee: User = { ...attendee, userId: 'u-other', email: 'bea@qeue.local', displayName: 'Bea Attendee' };

describe('my registrations', () => {
  it('signOutForgetsPreviousUsersData (WEB3)', async () => {
    let release = () => {};

    const held = new Promise<void>((resolve) => {
      release = resolve;
    });
    let listCalls = 0;
    mockApi({
      'GET /api/me/registrations?page=0': async () => {
        listCalls += 1;

        if (listCalls === 1) {
          return { body: pageOf([registration]) };
        }

        await held;
        return { body: pageOf([]) };
      },
      'GET /api/events?page=0': () => ({ body: pageOf([]) }),
      'POST /api/auth/login': () => ({
        body: { ...otherAttendee, tokenType: 'Bearer', accessToken: 'jwt-other', expiresAt: '2026-12-31T00:00:00Z' },
      }),
    });
    const user = userEvent.setup();
    const router = renderApp('/my/registrations', attendee);
    expect(await screen.findByText(event.title)).toBeInTheDocument();

    await user.click(within(screen.getByRole('banner')).getByRole('button', { name: new RegExp(attendee.displayName) }));
    await user.click(await screen.findByRole('menuitem', { name: 'Sign out' }));
    await act(() => router.navigate('/login'));
    await user.type(await screen.findByLabelText('Email'), otherAttendee.email);
    await user.type(screen.getByLabelText('Password'), 'correct-horse');
    await user.click(screen.getByRole('button', { name: 'Sign in' }));
    expect(await screen.findByRole('heading', { name: 'Browse events' })).toBeInTheDocument();
    await act(() => router.navigate('/my/registrations'));

    expect(await screen.findByText('Loading…')).toBeInTheDocument();
    expect(screen.queryByText(event.title)).not.toBeInTheDocument();
    release();
    expect(await screen.findByText('No registrations yet')).toBeInTheDocument();
  });

  // The test clock runs in UTC, so 10:00 proves the event's Halifax zone and not the browser zone (13:00)
  it('myRegistrationsShowsEventZone (CAP29)', async () => {
    mockApi({ 'GET /api/me/registrations?page=0': () => ({ body: pageOf([registration]) }) });
    renderApp('/my/registrations', attendee);

    expect(await screen.findByText(/10:00\sAM/)).toBeInTheDocument();
    expect(screen.queryByText(/1:00\sPM/)).not.toBeInTheDocument();
  });

  it('cancels a registration with POST to its cancel route (CAP13)', async () => {
    let current = registration;
    mockApi({
      'GET /api/me/registrations?page=0': () => ({ body: pageOf([current]) }),
      'POST /api/registrations/r1/cancel': () => {
        current = { ...registration, status: 'CANCELLED' };
        return { body: current };
      },
    });
    const user = userEvent.setup();
    renderApp('/my/registrations', attendee);

    await user.click(await screen.findByRole('button', { name: 'Cancel' }));
    const dialog = await screen.findByRole('alertdialog');
    await user.click(within(dialog).getByRole('button', { name: 'Cancel registration' }));

    expect(await screen.findByText('Cancelled')).toBeInTheDocument();
  });

  it('surveyLinkOnlyOnPastConfirmedRegistrations (WEB7)', async () => {
    const pastConfirmed = { ...registration, registrationId: 'r2', eventId: 'e2', eventTitle: 'Past Meetup', startsAt: '2020-03-01T18:00:00Z' };
    const pastCancelled = { ...pastConfirmed, registrationId: 'r3', eventId: 'e3', eventTitle: 'Dropped Meetup', status: 'CANCELLED' as const };
    mockApi({ 'GET /api/me/registrations?page=0': () => ({ body: pageOf([registration, pastConfirmed, pastCancelled]) }) });
    renderApp('/my/registrations', attendee);

    const surveyLinks = await screen.findAllByRole('link', { name: 'Survey' });
    expect(surveyLinks).toHaveLength(1);
    expect(surveyLinks[0]).toHaveAttribute('href', '/events/e2/survey');
  });

  it('checkedInRegistrationHasNoCancel (CAP30)', async () => {
    mockApi({ 'GET /api/me/registrations?page=0': () => ({ body: pageOf([{ ...registration, checkInStatus: 'CHECKED_IN' }]) }) });
    renderApp('/my/registrations', attendee);

    expect(await screen.findByRole('button', { name: 'Ticket' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Cancel' })).not.toBeInTheDocument();
  });
});
