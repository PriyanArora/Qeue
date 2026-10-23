import { screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import type { Survey } from '../lib/types';
import { attendee, event, mockApi, organizer, renderApp } from '../test/app';

const path = `/events/${event.id}/survey`;
const apiPath = `GET /api/events/${event.id}/surveys/active`;

const survey: Survey = {
  id: 's1',
  eventId: event.id,
  title: 'How was it?',
  status: 'ACTIVE',
  questions: [{ id: 'sq1', surveyId: 's1', questionText: 'Rate it', questionType: 'RATING_1_TO_5', required: true, sortOrder: 0 }],
};

describe('event survey page', () => {
  it('shows the empty state when no survey is open (404)', async () => {
    mockApi({ [apiPath]: () => ({ status: 404, body: { status: 404, detail: 'No active survey.' } }) });
    renderApp(path);

    expect(await screen.findByText('No active survey')).toBeInTheDocument();
  });

  it('shows an error with Retry, not the empty state, when the server fails', async () => {
    mockApi({ [apiPath]: () => ({ status: 500, body: { status: 500, detail: 'Database is down.' } }) });
    renderApp(path);

    expect(await screen.findByText('Database is down.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Retry' })).toBeInTheDocument();
    expect(screen.queryByText('No active survey')).not.toBeInTheDocument();
  });

  it('disables submit for a signed-in organizer and says why', async () => {
    mockApi({ 'GET /api/auth/me': () => ({ body: organizer }), [apiPath]: () => ({ body: survey }) });
    renderApp(path, organizer);

    expect(await screen.findByText('Sign in as an attendee to submit feedback.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Submit feedback' })).toBeDisabled();
  });

  it('keeps submit enabled for an attendee', async () => {
    mockApi({ 'GET /api/auth/me': () => ({ body: attendee }), [apiPath]: () => ({ body: survey }) });
    renderApp(path, attendee);

    expect(await screen.findByRole('button', { name: 'Submit feedback' })).toBeEnabled();
  });
});
