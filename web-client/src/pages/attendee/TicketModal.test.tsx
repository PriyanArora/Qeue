import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import type { Registration, Ticket } from '@/lib/types';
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

const ticket: Ticket = { registrationId: 'r1', eventId: event.id, ticketCode: 'QEUE-1234', issuedAt: '2026-01-01T00:00:00Z' };

describe('ticket modal', () => {
  it('says the copy failed when the clipboard write is refused', async () => {
    mockApi({
      'GET /api/me/registrations?page=0': () => ({ body: pageOf([registration]) }),
      'GET /api/me/registrations/r1/ticket': () => ({ body: ticket }),
    });
    const user = userEvent.setup();
    vi.spyOn(navigator.clipboard, 'writeText').mockRejectedValue(new Error('denied'));
    renderApp('/my/registrations', attendee);

    await user.click(await screen.findByRole('button', { name: 'Ticket' }));
    await user.click(await screen.findByRole('button', { name: 'Copy ticket code' }));

    expect(await screen.findByText('Could not copy. Select the code instead.')).toBeInTheDocument();
  });

  it('copyResultIsAnnounced (WEB15)', async () => {
    mockApi({
      'GET /api/me/registrations?page=0': () => ({ body: pageOf([registration]) }),
      'GET /api/me/registrations/r1/ticket': () => ({ body: ticket }),
    });
    const user = userEvent.setup();
    vi.spyOn(navigator.clipboard, 'writeText').mockResolvedValue();
    renderApp('/my/registrations', attendee);

    await user.click(await screen.findByRole('button', { name: 'Ticket' }));
    await user.click(await screen.findByRole('button', { name: 'Copy ticket code' }));

    expect(await screen.findByRole('status')).toHaveTextContent('Ticket code copied');
  });
});
