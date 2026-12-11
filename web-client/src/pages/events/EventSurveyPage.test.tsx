import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import type { Survey } from '@/lib/types';
import { attendee, event, organizer, renderApp } from '@/test/app';
import { mockApi } from '@/test/fetch';

const path = `/events/${event.id}/survey`;
const apiPath = `GET /api/events/${event.id}/surveys/active`;
const eventRoute = { [`GET /api/events/${event.id}`]: () => ({ body: event }) };

const survey: Survey = {
  id: 's1',
  eventId: event.id,
  title: 'How was it?',
  questions: [{ id: 'sq1', surveyId: 's1', questionText: 'Rate it', questionType: 'RATING_1_TO_5', required: true, sortOrder: 0 }],
};

const TOO_LONG = 'Answer is too long';

describe('event survey page', () => {
  it('surveyAnswerErrorShowsUnderItsQuestion (ERR7)', async () => {
    const twoTextQuestions: Survey = {
      ...survey,
      questions: [
        { id: 'sq1', surveyId: 's1', questionText: 'Best talk', questionType: 'TEXT', required: false, sortOrder: 0 },
        { id: 'sq2', surveyId: 's1', questionText: 'Anything else', questionType: 'TEXT', required: false, sortOrder: 1 },
      ],
    };
    mockApi({
      ...eventRoute,
      [apiPath]: () => ({ body: twoTextQuestions }),
      [`POST /api/events/${event.id}/surveys/${survey.id}/responses`]: () => ({
        status: 400,
        body: { status: 400, detail: 'Validation failed', fields: { 'answers[0].answerText': TOO_LONG } },
      }),
    });
    const user = userEvent.setup();
    renderApp(path, attendee);

    await user.type(await screen.findByLabelText(/Anything else/), 'More coffee');
    await user.click(screen.getByRole('button', { name: /Submit/ }));

    const anythingElse = screen.getByLabelText(/Anything else/);
    await waitFor(() => expect(anythingElse).toHaveAttribute('aria-invalid', 'true'));
    expect(anythingElse.closest('[data-slot="field"]')).toHaveTextContent(TOO_LONG);
    expect(screen.getByLabelText(/Best talk/)).toHaveAttribute('aria-invalid', 'false');
  });

  it('shows the empty state when no survey is open (404)', async () => {
    mockApi({ ...eventRoute, [apiPath]: () => ({ status: 404, body: { status: 404, detail: 'No active survey.' } }) });
    renderApp(path, attendee);

    expect(await screen.findByText('No active survey')).toBeInTheDocument();
  });

  it('shows the empty state when the event is not public (404)', async () => {
    const notFound = () => ({ status: 404, body: { status: 404, detail: 'Event not found.' } });
    mockApi({ [`GET /api/events/${event.id}`]: notFound, [apiPath]: notFound });
    renderApp(path, attendee);

    expect(await screen.findByText('No active survey')).toBeInTheDocument();
  });

  it('shows an error with Retry, not the empty state, when the server fails', async () => {
    mockApi({ ...eventRoute, [apiPath]: () => ({ status: 500, body: { status: 500, detail: 'Database is down.' } }) });
    renderApp(path, attendee);

    expect(await screen.findByText('Database is down.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Retry' })).toBeInTheDocument();
    expect(screen.queryByText('No active survey')).not.toBeInTheDocument();
  });

  it('signedOutVisitorIsAskedToSignInBeforeSurvey (WEB7)', async () => {
    const router = renderApp(path);

    expect(await screen.findByRole('button', { name: 'Sign in' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/login');
    expect(router.state.location.state).toEqual({ from: path });
  });

  it('sends a signed-in organizer to Forbidden instead of the survey', async () => {
    const router = renderApp(path, organizer);

    await waitFor(() => expect(router.state.location.pathname).toBe('/forbidden'));
  });

  it('keeps submit enabled for an attendee', async () => {
    mockApi({ ...eventRoute, [apiPath]: () => ({ body: survey }) });
    renderApp(path, attendee);

    expect(await screen.findByRole('button', { name: 'Submit feedback' })).toBeEnabled();
  });

  it('shows the event title in the survey breadcrumb', async () => {
    mockApi({ ...eventRoute, [apiPath]: () => ({ body: survey }) });
    renderApp(path, attendee);

    const breadcrumb = await screen.findByRole('navigation', { name: 'breadcrumb' });
    expect(within(breadcrumb).getByRole('link', { name: event.title })).toHaveAttribute('href', `/events/${event.id}`);
  });
});
