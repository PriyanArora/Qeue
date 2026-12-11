import { render } from '@testing-library/react';
import { MemoryRouter } from 'react-router';
import { App } from '@/App';
import { Toaster } from '@/components/ui/sonner';
import { setToken } from '@/lib/api';
import { AuthProvider } from '@/lib/auth';
import type { EventDetail, User } from '@/lib/types';
import { mockApi } from '@/test/fetch';

/** Mounts the real App at `path` with the same providers as main.tsx, signed in as `signedInAs` when given. */
export function renderApp(path: string, signedInAs?: User) {
  setToken(signedInAs ? 'test-token' : null);

  if (signedInAs) {
    mockApi({ 'GET /api/auth/me': () => ({ body: signedInAs }) });
  }

  return render(
    <MemoryRouter initialEntries={[path]}>
      <AuthProvider>
        <App />
        <Toaster />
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
