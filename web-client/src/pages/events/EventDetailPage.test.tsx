import { act, screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import type { EventDetail } from '@/lib/types';
import { event, renderApp } from '@/test/app';
import { mockApi, type Routes } from '@/test/fetch';

const secondEvent: EventDetail = { ...event, id: 'e2', title: 'Autumn Forum' };

/** The speakers, sessions and types an event page also reads, all empty. */
function emptySetup(eventId: string): Routes {
  return {
    [`GET /api/events/${eventId}/speakers`]: () => ({ body: [] }),
    [`GET /api/events/${eventId}/sessions`]: () => ({ body: [] }),
    [`GET /api/events/${eventId}/registration-types`]: () => ({ body: [] }),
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
});
