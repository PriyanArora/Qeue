import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import type { RegistrationQuestion, RegistrationType } from '@/lib/types';
import { attendee, event, renderApp } from '@/test/app';
import { mockApi } from '@/test/fetch';

const generalType: RegistrationType = {
  id: 't1',
  eventId: event.id,
  name: 'General',
  description: 'Standard admission',
  capacity: 50,
  active: true,
  sortOrder: 0,
};

const dietQuestion: RegistrationQuestion = {
  id: 'q1',
  eventId: event.id,
  questionText: 'Dietary needs',
  questionType: 'TEXT',
  required: true,
  sortOrder: 0,
  active: true,
};

describe('event registration', () => {
  it('blocks submit until the required question is answered, then confirms', async () => {
    const sent: unknown[] = [];

    const register = (body: unknown) => {
      sent.push(body);
      return { status: 201, body: { registrationId: 'r1', status: 'CONFIRMED' } };
    };

    mockApi({
      [`GET /api/events/${event.id}`]: () => ({ body: event }),
      [`GET /api/events/${event.id}/registration-types`]: () => ({ body: [generalType] }),
      [`GET /api/events/${event.id}/registration-questions`]: () => ({ body: [dietQuestion] }),
      [`POST /api/events/${event.id}/registrations`]: register,
    });
    const user = userEvent.setup();
    renderApp(`/events/${event.id}/register`, attendee);

    await user.click(await screen.findByRole('radio'));
    await user.click(screen.getByRole('button', { name: 'Confirm registration' }));

    expect(await screen.findByText('This question is required.')).toBeInTheDocument();
    expect(sent).toHaveLength(0);

    await user.type(screen.getByLabelText(/Dietary needs/), 'Vegan');
    await user.click(screen.getByRole('button', { name: 'Confirm registration' }));

    expect(await screen.findByText("You're registered!")).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'View my tickets' })).toHaveAttribute('href', '/my/registrations');
    expect(sent).toHaveLength(1);
    expect(sent[0]).toMatchObject({
      registrationTypeId: generalType.id,
      answers: [{ questionId: dietQuestion.id, answerText: 'Vegan' }],
    });
  });

  it('retries a failed submit with the same idempotency key', async () => {
    const keys: unknown[] = [];
    mockApi({
      [`GET /api/events/${event.id}`]: () => ({ body: event }),
      [`GET /api/events/${event.id}/registration-types`]: () => ({ body: [generalType] }),
      [`GET /api/events/${event.id}/registration-questions`]: () => ({ body: [] }),
      [`POST /api/events/${event.id}/registrations`]: (body) => {
        keys.push((body as { idempotencyKey: unknown }).idempotencyKey);
        return keys.length === 1
          ? { status: 503, body: { status: 503, detail: 'Try again shortly.' } }
          : { status: 201, body: { registrationId: 'r1', status: 'CONFIRMED' } };
      },
    });
    const user = userEvent.setup();
    renderApp(`/events/${event.id}/register`, attendee);

    await user.click(await screen.findByRole('radio'));
    const confirm = screen.getByRole('button', { name: 'Confirm registration' });
    await user.click(confirm);
    await waitFor(() => expect(keys).toHaveLength(1));
    await waitFor(() => expect(confirm).toBeEnabled());

    await user.click(confirm);
    expect(await screen.findByText("You're registered!")).toBeInTheDocument();

    expect(keys).toHaveLength(2);
    expect(keys[0]).toMatch(/^reg-/);
    expect(keys[1]).toBe(keys[0]);
  });

  it('shows registration closed once the event has started', async () => {
    const started = { ...event, startsAt: '2020-01-01T13:00:00Z', endsAt: '2099-01-01T21:00:00Z' };
    mockApi({
      [`GET /api/events/${event.id}`]: () => ({ body: started }),
      [`GET /api/events/${event.id}/registration-types`]: () => ({ body: [generalType] }),
      [`GET /api/events/${event.id}/registration-questions`]: () => ({ body: [] }),
    });
    renderApp(`/events/${event.id}/register`, attendee);

    expect(await screen.findByText('Registration closed')).toBeInTheDocument();
    expect(screen.getByText(/already started/)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Confirm registration' })).not.toBeInTheDocument();
  });

  it('shows an error with Retry instead of the form when the types fail to load, then recovers', async () => {
    const FAILED_ATTEMPTS = 4;
    let typeCalls = 0;
    mockApi({
      [`GET /api/events/${event.id}`]: () => ({ body: event }),
      [`GET /api/events/${event.id}/registration-types`]: () => {
        typeCalls += 1;
        // The first call and its three retries fail, so the error shows.
        return typeCalls <= FAILED_ATTEMPTS
          ? { status: 503, body: { status: 503, detail: 'Types are down.' } }
          : { body: [generalType] };
      },
      [`GET /api/events/${event.id}/registration-questions`]: () => ({ body: [] }),
    });
    const user = userEvent.setup();
    renderApp(`/events/${event.id}/register`, attendee);

    expect(await screen.findByText('Types are down.')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Confirm registration' })).not.toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Retry' }));

    expect(await screen.findByRole('radio')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Confirm registration' })).toBeInTheDocument();
  });

  it('replayedCancelledRegistrationShowsCancelled (CAP9)', async () => {
    mockApi({
      [`GET /api/events/${event.id}`]: () => ({ body: event }),
      [`GET /api/events/${event.id}/registration-types`]: () => ({ body: [generalType] }),
      [`GET /api/events/${event.id}/registration-questions`]: () => ({ body: [] }),
      [`POST /api/events/${event.id}/registrations`]: () => ({ status: 201, body: { registrationId: 'r1', status: 'CANCELLED' } }),
    });
    const user = userEvent.setup();
    renderApp(`/events/${event.id}/register`, attendee);

    await user.click(await screen.findByRole('radio'));
    await user.click(screen.getByRole('button', { name: 'Confirm registration' }));

    expect(await screen.findByText('This registration was cancelled')).toBeInTheDocument();
    expect(screen.queryByText("You're registered!")).not.toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'View my tickets' })).toHaveAttribute('href', '/my/registrations');
  });

  it('shows one success message after registering', async () => {
    mockApi({
      [`GET /api/events/${event.id}`]: () => ({ body: event }),
      [`GET /api/events/${event.id}/registration-types`]: () => ({ body: [generalType] }),
      [`GET /api/events/${event.id}/registration-questions`]: () => ({ body: [] }),
      [`POST /api/events/${event.id}/registrations`]: () => ({ status: 201, body: { registrationId: 'r1', status: 'CONFIRMED' } }),
    });
    const user = userEvent.setup();
    renderApp(`/events/${event.id}/register`, attendee);

    await user.click(await screen.findByRole('radio'));
    await user.click(screen.getByRole('button', { name: 'Confirm registration' }));

    expect(await screen.findByText("You're registered!")).toBeInTheDocument();
    expect(screen.getAllByText(/registered!/)).toHaveLength(1);
  });

  it('requiredToggleIsAnnounced (WEB15)', async () => {
    const guestQuestion: RegistrationQuestion = { ...dietQuestion, id: 'q2', questionText: 'Bringing a guest?', questionType: 'YES_NO' };
    const ratingQuestion: RegistrationQuestion = { ...dietQuestion, id: 'q3', questionText: 'Rate the venue', questionType: 'RATING_1_TO_5' };
    mockApi({
      [`GET /api/events/${event.id}`]: () => ({ body: event }),
      [`GET /api/events/${event.id}/registration-types`]: () => ({ body: [generalType] }),
      [`GET /api/events/${event.id}/registration-questions`]: () => ({ body: [guestQuestion, ratingQuestion] }),
    });
    renderApp(`/events/${event.id}/register`, attendee);

    expect(await screen.findByRole('group', { name: 'Bringing a guest? (required)' })).toBeInTheDocument();
    expect(screen.getByRole('group', { name: 'Rate the venue (required)' })).toBeInTheDocument();
  });
});

