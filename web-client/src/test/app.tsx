import { render } from '@testing-library/react';
import { createMemoryRouter } from 'react-router';
import { App } from '@/App';
import { setToken } from '@/lib/api';
import { createQueryClient } from '@/lib/query';
import { routes } from '@/routes';
import type { EventDetail, User } from '@/lib/types';
import { mockApi } from '@/test/fetch';

type Entry = string | { pathname: string; state: unknown };

/** Mounts the real App at `entry` with the app's routes, signed in as `signedInAs` when given, and returns its router. */
export function renderApp(entry: Entry, signedInAs?: User) {
  setToken(signedInAs ? 'test-token' : null);

  if (signedInAs) {
    mockApi({ 'GET /api/auth/me': () => ({ body: signedInAs }) });
  }

  const router = createMemoryRouter(routes, { initialEntries: [entry] });
  render(<App router={router} queryClient={createQueryClient({ retryDelay: 0 })} />);
  return router;
}

export const attendee: User = {
  userId: 'u-attendee',
  email: 'attendee@qeue.local',
  displayName: 'Ada Attendee',
  role: 'ATTENDEE',
};

export const organizer: User = {
  userId: 'u-organizer',
  email: 'organizer@qeue.local',
  displayName: 'Olu Organizer',
  role: 'ORGANIZER',
};

export const event: EventDetail = {
  id: 'e1',
  title: 'Spring Summit',
  description: 'A day of talks.',
  eventFormat: 'IN_PERSON',
  category: 'Tech',
  venueName: 'Main Hall',
  venueCity: 'Halifax',
  venueAddress: '1 Main St',
  timezone: 'America/Halifax',
  startsAt: '2099-06-20T13:00:00Z',
  endsAt: '2099-06-20T21:00:00Z',
  capacity: 100,
  status: 'PUBLISHED',
  createdAt: '2026-01-01T00:00:00Z',
  updatedAt: '2026-01-01T00:00:00Z',
};

export const draftEvent: EventDetail = { ...event, status: 'DRAFT' };

/** A one-page list response holding `items`, or page `number` of `totalPages` when given. */
export function pageOf<T>(items: T[], number = 0, totalPages = 1) {
  return { content: items, page: { size: 20, number, totalElements: items.length, totalPages } };
}
