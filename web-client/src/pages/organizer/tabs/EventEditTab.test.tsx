import { fireEvent, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { toast } from 'sonner';
import { draftEvent, event, organizer, renderApp } from '@/test/app';
import { mockApi, type Routes } from '@/test/fetch';

const detailsPath = `/organizer/events/${event.id}/details`;
const startedDraft = { ...draftEvent, startsAt: '2020-06-20T13:00:00Z', endsAt: '2020-06-20T21:00:00Z' };

function mockEdit(save: Routes[string]) {
  mockApi({
    [`GET /api/organizer/events/${event.id}`]: () => ({ body: draftEvent }),
    [`PUT /api/organizer/events/${event.id}`]: save,
  });
}

describe('organizer event details', () => {
  it('sends the start typed in the event timezone (Halifax) as an ISO instant', async () => {
    const save = vi.fn(() => ({ body: draftEvent }));
    mockEdit(save);
    const user = userEvent.setup();
    renderApp(detailsPath, organizer);

    // 10:00 Halifax daylight time (UTC-3) is 13:00Z, and a browser-zone parse under the UTC test clock would send 10:00Z.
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

  it('keeps the tabs on screen and only warns when the refetch after a save fails (WEB3)', async () => {
    const warn = vi.spyOn(toast, 'error').mockImplementation(() => '');
    let loads = 0;
    mockApi({
      [`GET /api/organizer/events/${event.id}`]: () => {
        loads += 1;
        return loads === 1 ? { body: draftEvent } : { status: 503, body: { status: 503, detail: 'Event service is down.' } };
      },
      [`PUT /api/organizer/events/${event.id}`]: () => ({ body: draftEvent }),
    });
    const user = userEvent.setup();
    renderApp(detailsPath, organizer);

    await user.click(await screen.findByRole('button', { name: 'Save changes' }));

    await vi.waitFor(() => expect(warn).toHaveBeenCalledWith('Event service is down.'));
    expect(screen.getByRole('link', { name: /Agenda/ })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Retry' })).not.toBeInTheDocument();
  });

  it('serverErrorToastShowsRequestId (ERR14)', async () => {
    const failed = vi.spyOn(toast, 'error').mockImplementation(() => '');
    mockEdit(() => ({
      status: 500,
      body: { status: 500, detail: 'Unexpected server error' },
      headers: { 'X-Request-ID': 'req-500' },
    }));
    const user = userEvent.setup();
    renderApp(detailsPath, organizer);

    await user.click(await screen.findByRole('button', { name: 'Save changes' }));

    await vi.waitFor(() => expect(failed).toHaveBeenCalledWith('Unexpected server error Request ID: req-500'));
  });

  it('publishedEventDetailsAreReadOnly (WEB7)', async () => {
    mockApi({ [`GET /api/organizer/events/${event.id}`]: () => ({ body: event }) });
    renderApp(detailsPath, organizer);

    expect(await screen.findByLabelText('Event title')).toBeDisabled();
    expect(screen.queryByRole('button', { name: 'Save changes' })).not.toBeInTheDocument();
    expect(screen.getByText(/can no longer be changed/)).toBeInTheDocument();
  });

  it('publishDialogSaysSetupLocks (WEB7)', async () => {
    mockApi({ [`GET /api/organizer/events/${event.id}`]: () => ({ body: draftEvent }) });
    const user = userEvent.setup();
    renderApp(detailsPath, organizer);

    await user.click(await screen.findByRole('button', { name: 'Publish' }));

    const dialog = await screen.findByRole('alertdialog');
    expect(dialog).toHaveTextContent('Details, registration types and questions lock once it is published.');
  });

  it('startedDraftOffersNoPublish (CAP20)', async () => {
    mockApi({ [`GET /api/organizer/events/${event.id}`]: () => ({ body: startedDraft }) });
    renderApp(detailsPath, organizer);

    expect(await screen.findByText('The start time has passed. Change the dates to publish.')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Publish' })).not.toBeInTheDocument();
  });

  it('timezonePickerSendsTheChosenZone (EVT2)', async () => {
    const save = vi.fn(() => ({ body: draftEvent }));
    mockEdit(save);
    const user = userEvent.setup();
    renderApp(detailsPath, organizer);

    const timezone = await screen.findByRole('combobox', { name: 'Timezone' });
    await user.clear(timezone);
    await user.type(timezone, 'Tokyo');
    await user.click(await screen.findByRole('option', { name: 'Asia/Tokyo' }));
    await user.click(screen.getByRole('button', { name: 'Save changes' }));

    await vi.waitFor(() => expect(save).toHaveBeenCalledTimes(1));
    expect(save).toHaveBeenCalledWith(expect.objectContaining({ timezone: 'Asia/Tokyo' }));
  });
});
