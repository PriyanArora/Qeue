import { act, screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import type { EventDetail, RegistrationType } from '@/lib/types';
import { attendee, event, renderApp } from '@/test/app';
import { mockApi, type Routes } from '@/test/fetch';

const secondEvent: EventDetail = { ...event, id: 'e2', title: 'Autumn Forum' };

const fullType: RegistrationType = {
  id: 't1',
  eventId: event.id,
  name: 'General',
  description: '',
  capacity: 1,
  active: true,
  sortOrder: 0,
};

const notFound = { status: 404, body: { title: 'Not Found', status: 404, detail: 'Event not found' } };

/** The speakers, sessions, types and seats an event page also reads, all empty. */
function emptySetup(eventId: string): Routes {
  return {
    [`GET /api/events/${eventId}/speakers`]: () => ({ body: [] }),
    [`GET /api/events/${eventId}/sessions`]: () => ({ body: [] }),
    [`GET /api/events/${eventId}/registration-types`]: () => ({ body: [] }),
    [`GET /api/events/${eventId}/availability`]: () => ({ body: { availableSeats: 10, registrationTypes: [] } }),
  };
}

describe('event page', () => {
  it('newEventIdNeverShowsPreviousEvent (WEB3)', async () => {
    let release = () => {};

    const held = new Promise<void>((resolve) => {
      release = resolve;
    });
    mockApi({
      [`GET /api/events/${event.id}`]: () => ({ body: event }),
      ...emptySetup(event.id),
      [`GET /api/events/${secondEvent.id}`]: async () => {
        await held;
        return { body: secondEvent };
      },
      ...emptySetup(secondEvent.id),
    });
    const router = renderApp(`/events/${event.id}`);
    expect(await screen.findByRole('heading', { name: event.title })).toBeInTheDocument();

    await act(() => router.navigate(`/events/${secondEvent.id}`));

    expect(await screen.findByText('Loading event…')).toBeInTheDocument();
    expect(screen.queryByRole('heading', { name: event.title })).not.toBeInTheDocument();
    release();
    expect(await screen.findByRole('heading', { name: secondEvent.title })).toBeInTheDocument();
  });

  it('forbiddenShowsAtOnceWithoutRetry (WEB3)', async () => {
    let calls = 0;
    mockApi({
      [`GET /api/events/${event.id}`]: () => {
        calls += 1;
        return { status: 403, body: { title: 'Forbidden', status: 403, detail: 'Not yours.' } };
      },
      ...emptySetup(event.id),
    });

    renderApp(`/events/${event.id}`);

    expect(await screen.findByText('Not yours.')).toBeInTheDocument();
    expect(calls).toBe(1);
  });

  it('soldOutEventShowsSoldOutBeforeTheForm (WEB11)', async () => {
    mockApi({
      [`GET /api/events/${event.id}`]: () => ({ body: event }),
      ...emptySetup(event.id),
      [`GET /api/events/${event.id}/registration-types`]: () => ({ body: [fullType] }),
      [`GET /api/events/${event.id}/availability`]: () => ({
        body: { availableSeats: 0, registrationTypes: [{ registrationTypeId: fullType.id, availableSeats: 0 }] },
      }),
    });

    renderApp(`/events/${event.id}`);

    expect(await screen.findByRole('button', { name: 'Sold out' })).toBeDisabled();
    expect(screen.getByText('General').closest('[data-slot="item"]')).toHaveTextContent('Sold out');
    expect(screen.queryByRole('button', { name: /Sign in to register/ })).not.toBeInTheDocument();
  });

  it('registeredAttendeeSeesAlreadyRegisteredBeforeTheForm (WEB11)', async () => {
    mockApi({
      [`GET /api/events/${event.id}`]: () => ({ body: event }),
      ...emptySetup(event.id),
      [`GET /api/me/events/${event.id}/registration`]: () => ({ body: { registrationId: 'r1' } }),
    });

    renderApp(`/events/${event.id}`, attendee);

    expect(await screen.findByText('Already registered')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'View your ticket' })).toHaveAttribute('href', '/my/registrations');
    expect(screen.queryByRole('button', { name: /Register for this event/ })).not.toBeInTheDocument();
  });

  it('missingAvailabilityKeepsRegisterButton (WEB11)', async () => {
    mockApi({
      [`GET /api/events/${event.id}`]: () => ({ body: event }),
      ...emptySetup(event.id),
      [`GET /api/events/${event.id}/availability`]: () => notFound,
      [`GET /api/me/events/${event.id}/registration`]: () => ({ body: { registrationId: null } }),
    });

    renderApp(`/events/${event.id}`, attendee);

    expect(await screen.findByRole('button', { name: /Register for this event/ })).toBeEnabled();
  });
});
