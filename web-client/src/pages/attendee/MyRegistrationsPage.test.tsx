import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import type { Registration } from '@/lib/types';
import { attendee, event, renderApp } from '@/test/app';
import { mockApi } from '@/test/fetch';

const registration: Registration = {
  registrationId: 'r1',
  eventId: event.id,
  eventTitle: event.title,
  startsAt: event.startsAt,
  attendeeId: attendee.userId,
  attendeeEmail: attendee.email,
  attendeeDisplayNameSnapshot: attendee.displayName,
  status: 'CONFIRMED',
  checkInStatus: 'NOT_CHECKED_IN',
  createdAt: '2026-01-01T00:00:00Z',
  answers: [],
};

describe('my registrations', () => {
  it('cancels a registration with POST to its cancel route (CAP13)', async () => {
    mockApi({
      'GET /api/me/registrations': () => ({ body: [registration] }),
      'POST /api/registrations/r1/cancel': () => ({ body: { ...registration, status: 'CANCELLED' } }),
    });
    const user = userEvent.setup();
    renderApp('/my/registrations', attendee);

    await user.click(await screen.findByRole('button', { name: 'Cancel' }));
    const dialog = await screen.findByRole('alertdialog');
    await user.click(within(dialog).getByRole('button', { name: 'Cancel registration' }));

    expect(await screen.findByText('Cancelled')).toBeInTheDocument();
  });
});
