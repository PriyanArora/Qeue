import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, describe, expect, it, vi } from 'vitest';
import type { CheckInResponse } from '../../../lib/types';
import { event, mockApi, organizer, renderApp } from '../../../test/app';

afterEach(() => vi.unstubAllGlobals());

describe('organizer check-in', () => {
  it('reports the first scan as checked in and a repeat scan as already checked in', async () => {
    let scans = 0;
    mockApi({
      'GET /api/auth/me': () => ({ body: organizer }),
      [`GET /api/organizer/events/${event.id}`]: () => ({ body: event }),
      [`POST /api/organizer/events/${event.id}/check-in`]: (body) => {
        expect(body).toEqual({ ticketCode: 'K7QM2XWJ' });
        scans += 1;
        const reply: CheckInResponse = {
          status: 'CHECKED_IN',
          registrationId: 'r1',
          attendeeEmail: 'attendee@qeue.local',
          checkedInAt: '2026-06-20T13:05:00Z',
          firstCheckIn: scans === 1,
        };
        return { body: reply };
      },
    });
    const user = userEvent.setup();
    renderApp(`/organizer/events/${event.id}/check-in`, organizer);

    const scan = async () => {
      await user.type(await screen.findByLabelText('Ticket code'), 'k7qm2xwj');
      await user.click(screen.getByRole('button', { name: 'Check in' }));
    };

    await scan();
    const result = await screen.findByRole('status');
    expect(result).toHaveTextContent('Checked in successfully');
    expect(result).toHaveTextContent('attendee@qeue.local');

    await scan();
    await waitFor(() => expect(screen.getByRole('status')).toHaveTextContent('Already checked in'));
    expect(screen.getByRole('status')).not.toHaveTextContent('Checked in successfully');
    expect(scans).toBe(2);
  });
});
