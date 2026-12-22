import { act, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import type { EventDetail, RegistrationType, Session } from '@/lib/types';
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

const session: Session = {
  id: 's1',
  eventId: event.id,
  title: 'Opening talk',
  description: 'Welcome.',
  startsAt: event.startsAt,
  endsAt: event.endsAt,
  roomName: 'Hall A',
  capacity: 50,
  status: 'PUBLISHED',
  speakers: [],
};

const serverError = { status: 500, body: { title: 'Internal Server Error', status: 500, detail: 'Unexpected server error' } };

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

  it('agendaLoadErrorShowsRetryNotComingSoon (ERR15)', async () => {
    let sessionsFail = true;
    mockApi({
      [`GET /api/events/${event.id}`]: () => ({ body: event }),
      ...emptySetup(event.id),
      [`GET /api/events/${event.id}/sessions`]: () => (sessionsFail ? serverError : { body: [session] }),
    });
    const user = userEvent.setup();
    renderApp(`/events/${event.id}`);

    const alert = await screen.findByRole('alert');
    expect(within(alert).getByText('Unexpected server error')).toBeInTheDocument();
    expect(screen.queryByText('Agenda coming soon')).not.toBeInTheDocument();

    sessionsFail = false;
    await user.click(within(alert).getByRole('button', { name: 'Retry' }));

    expect(await screen.findByText(session.title)).toBeInTheDocument();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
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
    expect(screen.queryByRole('link', { name: /Sign in to register/ })).not.toBeInTheDocument();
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
    expect(screen.queryByRole('link', { name: /Register for this event/ })).not.toBeInTheDocument();
  });

  it('missingAvailabilityKeepsRegisterButton (WEB11)', async () => {
    mockApi({
      [`GET /api/events/${event.id}`]: () => ({ body: event }),
      ...emptySetup(event.id),
      [`GET /api/events/${event.id}/availability`]: () => notFound,
      [`GET /api/me/events/${event.id}/registration`]: () => ({ body: { registrationId: null } }),
    });

    renderApp(`/events/${event.id}`, attendee);

    expect(await screen.findByRole('link', { name: /Register for this event/ })).toHaveAttribute('href', `/events/${event.id}/register`);
  });

  it('failedSessionCheckOffersRegisterNotSignIn (WEB17)', async () => {
    mockApi({
      [`GET /api/events/${event.id}`]: () => ({ body: event }),
      ...emptySetup(event.id),
    });
    renderApp(`/events/${event.id}`, attendee);
    mockApi({ 'GET /api/auth/me': () => serverError });

    expect(await screen.findByText('Unexpected server error')).toBeInTheDocument();
    expect(await screen.findByRole('link', { name: 'Register for this event' })).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Sign in to register' })).not.toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Create an account' })).not.toBeInTheDocument();
  });

  it('organizerImagesSendNoReferrer (WEB9)', async () => {
    const bannerUrl = 'https://images.example.com/banner.jpg';
    const photoUrl = 'https://images.example.com/grace.jpg';
    const speaker = { id: 'sp1', eventId: event.id, name: 'Grace Hopper', title: 'Admiral', organization: 'Navy', bio: '', photoUrl };
    const created: HTMLImageElement[] = [];
    const NativeImage = window.Image;
    // Avatar preloads the photo through window.Image, so every preload is recorded.
    vi.stubGlobal('Image', function RecordedImage() {
      const image = new NativeImage();
      created.push(image);
      return image;
    });
    mockApi({
      [`GET /api/events/${event.id}`]: () => ({ body: { ...event, bannerImageUrl: bannerUrl } }),
      ...emptySetup(event.id),
      [`GET /api/events/${event.id}/speakers`]: () => ({ body: [speaker] }),
    });
    renderApp(`/events/${event.id}`);

    expect(await screen.findByText('Grace Hopper')).toBeInTheDocument();
    const banner = document.querySelector(`img[src="${bannerUrl}"]`);
    expect(banner).toHaveAttribute('referrerpolicy', 'no-referrer');
    await vi.waitFor(() => expect(created.some((image) => image.src === photoUrl)).toBe(true));
    expect(created.filter((image) => image.src === photoUrl).every((image) => image.referrerPolicy === 'no-referrer')).toBe(true);
  });
});
