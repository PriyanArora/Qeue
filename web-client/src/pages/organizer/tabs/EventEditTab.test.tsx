import { fireEvent, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { toast } from 'sonner';
import { event, mockApi, organizer, renderApp, type Routes } from '../../../test/app';

const detailsPath = `/organizer/events/${event.id}/details`;

function mockEdit(save: Routes[string]) {
  mockApi({
    'GET /api/auth/me': () => ({ body: organizer }),
    [`GET /api/organizer/events/${event.id}`]: () => ({ body: event }),
    [`PUT /api/organizer/events/${event.id}`]: save,
  });
}

describe('organizer event details', () => {
  it('sends the start typed in the event timezone (Halifax) as an ISO instant', async () => {
    const save = vi.fn(() => ({ body: event }));
    mockEdit(save);
    const user = userEvent.setup();
    renderApp(detailsPath, organizer);

    // 10:00 Halifax daylight time (UTC-3) is 13:00Z; the test clock runs in UTC, so a browser-zone parse would send 10:00Z.
    fireEvent.change(await screen.findByLabelText('Starts at'), { target: { value: '2099-06-20T10:00' } });
    await user.click(screen.getByRole('button', { name: 'Save changes' }));

    await vi.waitFor(() => expect(save).toHaveBeenCalledTimes(1));
    expect(save).toHaveBeenCalledWith(
      expect.objectContaining({ timezone: 'America/Halifax', startsAt: '2099-06-20T13:00:00.000Z', endsAt: '2099-06-20T21:00:00.000Z' }),
    );
  });

  it('shows ProblemDetail field errors under the matching fields', async () => {
    mockEdit(() => ({
      status: 400,
      body: { status: 400, detail: 'Validation failed.', fields: { title: 'Title is too long.', capacity: 'Capacity is below sold seats.' } },
    }));
    const user = userEvent.setup();
    renderApp(detailsPath, organizer);

    await user.click(await screen.findByRole('button', { name: 'Save changes' }));

    expect(await screen.findByText('Title is too long.')).toBeInTheDocument();
    expect(screen.getByText('Capacity is below sold seats.')).toBeInTheDocument();
    expect(screen.getByLabelText('Event title')).toHaveAttribute('aria-invalid', 'true');
  });

  it('keeps the tabs on screen and only warns when the refetch after a save fails', async () => {
    const warn = vi.spyOn(toast, 'error').mockImplementation(() => '');
    let loads = 0;
    mockApi({
      'GET /api/auth/me': () => ({ body: organizer }),
      [`GET /api/organizer/events/${event.id}`]: () => {
        loads += 1;
        return loads === 1 ? { body: event } : { status: 503, body: { status: 503, detail: 'Event service is down.' } };
      },
      [`PUT /api/organizer/events/${event.id}`]: () => ({ body: event }),
    });
    const user = userEvent.setup();
    renderApp(detailsPath, organizer);

    await user.click(await screen.findByRole('button', { name: 'Save changes' }));

    await vi.waitFor(() => expect(warn).toHaveBeenCalledWith('Event service is down.'));
    expect(screen.getByRole('tab', { name: /Agenda/ })).toBeInTheDocument();
    expect(screen.queryByText('Could not load this event')).not.toBeInTheDocument();
  });
});
