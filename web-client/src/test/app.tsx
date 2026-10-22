import { render } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { vi } from 'vitest';
import { App } from '../App';
import { AuthProvider } from '../lib/auth';
import { setToken } from '../lib/api';
import type { EventDetail, User } from '../lib/types';

interface Reply {
  status?: number;
  body?: unknown;
}

/** Handlers keyed by "METHOD /path"; each gets the parsed JSON request body. */
export type Routes = Record<string, (body: unknown) => Reply>;

/** Replaces global fetch so api.ts runs for real against canned JSON replies. */
export function mockApi(routes: Routes) {
  const fetchMock = vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
    const key = `${init?.method ?? 'GET'} ${String(input)}`;
    const handler = routes[key];
    const reply: Reply = handler
      ? handler(typeof init?.body === 'string' ? JSON.parse(init.body) : undefined)
      : { status: 500, body: { title: 'Unmocked', status: 500, detail: `Unmocked ${key}` } };
    return new Response(reply.body === undefined ? null : JSON.stringify(reply.body), {
      status: reply.status ?? 200,
      headers: { 'Content-Type': 'application/json' },
    });
  });
  vi.stubGlobal('fetch', fetchMock);
  return fetchMock;
}

/** Mounts the real App at `path` with the same providers as main.tsx. */
export function renderApp(path: string, signedInAs?: User) {
  setToken(signedInAs ? 'test-token' : null);
  return render(
    <MemoryRouter initialEntries={[path]}>
      <AuthProvider>
        <App />
      </AuthProvider>
    </MemoryRouter>,
  );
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
  organizerId: organizer.userId,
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
