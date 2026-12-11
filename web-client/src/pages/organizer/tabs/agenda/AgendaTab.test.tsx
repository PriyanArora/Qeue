import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { event, organizer, renderApp } from '@/test/app';
import { mockApi } from '@/test/fetch';

const cancelledEvent = { ...event, status: 'CANCELLED' as const };
const speaker = { id: 'sp1', eventId: event.id, name: 'Grace Hopper', title: 'Admiral', organization: 'Navy', bio: '' };
const session = {
  id: 's1',
  eventId: event.id,
  title: 'Opening talk',
  description: '',
  startsAt: '2099-06-20T13:00:00Z',
  endsAt: '2099-06-20T14:00:00Z',
  roomName: 'Hall A',
  capacity: 50,
  status: 'PUBLISHED' as const,
  speakers: [],
};
const survey = { id: 'sv1', eventId: event.id, title: 'Feedback', questions: [] };

describe('cancelled event agenda and surveys', () => {
  it('cancelledEventHidesAgendaAndSurveyWrites (WEB7)', async () => {
    const base = `/api/organizer/events/${event.id}`;
    mockApi({
      [`GET ${base}`]: () => ({ body: cancelledEvent }),
      [`GET ${base}/speakers`]: () => ({ body: [speaker] }),
      [`GET ${base}/sessions`]: () => ({ body: [session] }),
      [`GET ${base}/surveys`]: () => ({ body: [survey] }),
    });
    const user = userEvent.setup();
    renderApp(`/organizer/events/${event.id}/agenda`, organizer);

    expect(await screen.findByText('Grace Hopper')).toBeInTheDocument();
    expect(await screen.findByText('Opening talk')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Add speaker|Add session/ })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /^(Edit|Remove) / })).not.toBeInTheDocument();

    await user.click(screen.getByRole('link', { name: /Surveys/ }));

    expect(await screen.findByRole('button', { name: 'View submissions' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Create/ })).not.toBeInTheDocument();
  });
});

describe('agenda dialogs', () => {
  it('dialogShowsServerFieldError (ERR7)', async () => {
    const base = `/api/organizer/events/${event.id}`;
    const badPhoto = 'Photo URL must start with https://';
    mockApi({
      [`GET ${base}`]: () => ({ body: { ...event, status: 'DRAFT' as const } }),
      [`GET ${base}/speakers`]: () => ({ body: [] }),
      [`GET ${base}/sessions`]: () => ({ body: [] }),
      [`POST ${base}/speakers`]: () => ({
        status: 400,
        body: { status: 400, detail: 'Validation failed', fields: { photoUrl: badPhoto } },
      }),
    });
    const user = userEvent.setup();
    renderApp(`/organizer/events/${event.id}/agenda`, organizer);

    await user.click(await screen.findByRole('button', { name: 'Add speaker' }));
    await user.type(screen.getByLabelText('Name'), 'Ada Lovelace');
    await user.type(screen.getByLabelText('Photo URL'), 'http://example.com/ada.png');
    await user.click(screen.getByRole('button', { name: 'Add speaker' }));

    const photo = screen.getByLabelText('Photo URL');
    await waitFor(() => expect(photo).toHaveAttribute('aria-invalid', 'true'));
    expect(photo.closest('[data-slot="field"]')).toHaveTextContent(badPhoto);
    expect(screen.getByRole('dialog', { name: 'New speaker' })).toBeInTheDocument();
  });
});

describe('agenda main job', () => {
  it('organizerAddsASession (PLT27)', async () => {
    const base = `/api/organizer/events/${event.id}`;
    const sessions: unknown[] = [];
    const sent: unknown[] = [];
    mockApi({
      [`GET ${base}`]: () => ({ body: { ...event, status: 'DRAFT' as const } }),
      [`GET ${base}/speakers`]: () => ({ body: [] }),
      [`GET ${base}/sessions`]: () => ({ body: sessions }),
      [`POST ${base}/sessions`]: (body) => {
        sent.push(body);
        sessions.push(session);
        return { status: 201, body: session };
      },
    });
    const user = userEvent.setup();
    renderApp(`/organizer/events/${event.id}/agenda`, organizer);

    await user.click(await screen.findByRole('button', { name: 'Add session' }));
    const dialog = screen.getByRole('dialog', { name: 'New session' });
    await user.type(within(dialog).getByLabelText('Title'), 'Opening talk');
    fireEvent.change(within(dialog).getByLabelText('Starts at'), { target: { value: '2099-06-20T10:00' } });
    fireEvent.change(within(dialog).getByLabelText('Ends at'), { target: { value: '2099-06-20T11:00' } });
    await user.type(within(dialog).getByLabelText('Room'), 'Hall A');
    await user.click(within(dialog).getByRole('button', { name: 'Add session' }));

    expect(await screen.findByText('Opening talk')).toBeInTheDocument();
    expect(sent).toEqual([{
      title: 'Opening talk',
      description: '',
      startsAt: '2099-06-20T13:00:00.000Z',
      endsAt: '2099-06-20T14:00:00.000Z',
      roomName: 'Hall A',
      capacity: 50,
      status: 'DRAFT',
      speakerIds: [],
    }]);
  });
});
