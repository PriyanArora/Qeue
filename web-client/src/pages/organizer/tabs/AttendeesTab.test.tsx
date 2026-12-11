import { cleanup, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { toast } from 'sonner';
import { describe, expect, it, vi } from 'vitest';
import type { Registration, RegistrationQuestion } from '@/lib/types';
import { event, organizer, pageOf, renderApp } from '@/test/app';
import { mockApi } from '@/test/fetch';

const REVOKE_WAIT_MS = 3_000;

const question: RegistrationQuestion = {
  id: 'q1',
  eventId: event.id,
  questionText: 'Dietary needs',
  questionType: 'TEXT',
  required: false,
  sortOrder: 0,
  active: true,
};

const registration: Registration = {
  registrationId: 'r1',
  eventId: event.id,
  eventTitle: event.title,
  startsAt: event.startsAt,
  timezone: event.timezone,
  attendeeId: 'u1',
  attendeeEmail: 'ada@qeue.local',
  attendeeDisplayNameSnapshot: 'Ada Attendee',
  status: 'CONFIRMED',
  checkInStatus: 'NOT_CHECKED_IN',
  createdAt: '2026-01-02T00:00:00Z',
  answers: [
    { questionId: 'q1', answerText: 'Vegan' },
  ],
};

describe('attendees tab', () => {
  it('labels each answer with its question text', async () => {
    mockApi({
      [`GET /api/organizer/events/${event.id}`]: () => ({ body: event }),
      [`GET /api/organizer/events/${event.id}/registration-types`]: () => ({ body: [] }),
      [`GET /api/organizer/events/${event.id}/registration-questions`]: () => ({ body: [question] }),
      [`GET /api/organizer/events/${event.id}/registrations?page=0`]: () => ({ body: pageOf([registration]) }),
    });
    const user = userEvent.setup();
    renderApp(`/organizer/events/${event.id}/attendees`, organizer);

    await user.click(await screen.findByRole('button', { name: 'View details for ada@qeue.local' }));

    expect(await screen.findByText('Dietary needs')).toBeInTheDocument();
    expect(screen.getByText('Vegan')).toBeInTheDocument();
  });

  it('attendeeFiltersSurviveReload (WEB8)', async () => {
    const base = `/api/organizer/events/${event.id}`;
    mockApi({
      [`GET ${base}`]: () => ({ body: event }),
      [`GET ${base}/registration-types`]: () => ({ body: [] }),
      [`GET ${base}/registration-questions`]: () => ({ body: [question] }),
      [`GET ${base}/registrations?page=0`]: () => ({ body: pageOf([registration]) }),
      [`GET ${base}/registrations?status=CANCELLED&page=0`]: () => ({ body: pageOf([]) }),
      [`GET ${base}/registrations?status=CANCELLED&query=ada&page=0`]: () => ({ body: pageOf([{ ...registration, status: 'CANCELLED' }]) }),
    });
    const user = userEvent.setup();
    const router = renderApp(`/organizer/events/${event.id}/attendees`, organizer);

    await user.click(await screen.findByRole('combobox', { name: 'Filter by status' }));
    await user.click(await screen.findByRole('option', { name: 'Cancelled' }));

    expect(await screen.findByText('No attendees found')).toBeInTheDocument();
    expect(router.state.location.search).toBe('?status=CANCELLED');

    cleanup();
    renderApp(`/organizer/events/${event.id}/attendees?status=CANCELLED&q=ada`, organizer);

    expect(await screen.findByRole('button', { name: 'View details for ada@qeue.local' })).toBeInTheDocument();
    expect(screen.getByLabelText('Search attendees')).toHaveValue('ada');
    expect(screen.getByRole('combobox', { name: 'Filter by status' })).toHaveTextContent('Cancelled');
  });

  it('csvExportKeepsItsUrlUntilTheDownloadStarts (WEB3)', async () => {
    const base = `/api/organizer/events/${event.id}`;
    mockApi({
      [`GET ${base}`]: () => ({ body: event }),
      [`GET ${base}/registration-types`]: () => ({ body: [] }),
      [`GET ${base}/registration-questions`]: () => ({ body: [] }),
      [`GET ${base}/registrations?page=0`]: () => ({ body: pageOf([registration]) }),
      [`GET ${base}/registrations/export.csv`]: () => ({ body: 'email' }),
    });
    const revoke = vi.fn();
    // jsdom has no object URLs, so a subclass adds the two the export uses.
    vi.stubGlobal('URL', class extends URL {
      static createObjectURL = () => 'blob:registrations';
      static revokeObjectURL = revoke;
    });
    const clicked = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {});
    const downloaded = vi.spyOn(toast, 'success').mockImplementation(() => '');
    const user = userEvent.setup();
    renderApp(`/organizer/events/${event.id}/attendees`, organizer);

    await user.click(await screen.findByRole('button', { name: 'Export CSV' }));

    await vi.waitFor(() => expect(downloaded).toHaveBeenCalledWith('CSV downloaded.'));
    expect(clicked).toHaveBeenCalledOnce();
    expect(revoke).not.toHaveBeenCalled();
    await vi.waitFor(() => expect(revoke).toHaveBeenCalledWith('blob:registrations'), { timeout: REVOKE_WAIT_MS });
  });
});
