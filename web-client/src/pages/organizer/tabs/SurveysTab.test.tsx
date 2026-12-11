import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import type { Survey } from '@/lib/types';
import { event, organizer, renderApp } from '@/test/app';
import { mockApi } from '@/test/fetch';

const survey: Survey = {
  id: 'sv1',
  eventId: event.id,
  title: 'Post-event feedback',
  questions: [{
    id: 'sq1',
    surveyId: 'sv1',
    questionText: 'How was the event?',
    questionType: 'RATING_1_TO_5',
    required: true,
    sortOrder: 0,
  }],
};

describe('surveys tab main job', () => {
  it('organizerCreatesASurvey (PLT27)', async () => {
    const base = `/api/organizer/events/${event.id}`;
    const surveys: Survey[] = [];
    const sent: unknown[] = [];
    mockApi({
      [`GET ${base}`]: () => ({ body: event }),
      [`GET ${base}/surveys`]: () => ({ body: surveys }),
      [`POST ${base}/surveys`]: (body) => {
        sent.push(body);
        surveys.push(survey);
        return { status: 201, body: survey };
      },
    });
    const user = userEvent.setup();
    renderApp(`/organizer/events/${event.id}/surveys`, organizer);

    await user.click(await screen.findByRole('button', { name: 'Create survey' }));
    const dialog = screen.getByRole('dialog', { name: 'Create survey' });
    await user.type(within(dialog).getByLabelText('Survey title'), 'Post-event feedback');
    await user.type(within(dialog).getByLabelText('Question 1'), 'How was the event?');
    await user.click(within(dialog).getByRole('button', { name: 'Create survey' }));

    expect(await screen.findByText('Post-event feedback')).toBeInTheDocument();
    expect(screen.getByText('1 question')).toBeInTheDocument();
    expect(sent).toEqual([{
      title: 'Post-event feedback',
      questions: [{ questionText: 'How was the event?', questionType: 'RATING_1_TO_5', required: true, sortOrder: 0 }],
    }]);
  });
});
