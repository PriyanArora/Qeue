import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import type { RegistrationQuestion } from '@/lib/types';
import { draftEvent, organizer, renderApp } from '@/test/app';
import { mockApi } from '@/test/fetch';

const question: RegistrationQuestion = {
  id: 'q1',
  eventId: draftEvent.id,
  questionText: 'Any dietary restrictions?',
  questionType: 'TEXT',
  required: true,
  sortOrder: 1,
  active: true,
};

describe('registration tab main job', () => {
  it('organizerAddsARegistrationQuestion (PLT27)', async () => {
    const base = `/api/organizer/events/${draftEvent.id}`;
    const questions: RegistrationQuestion[] = [];
    const sent: unknown[] = [];
    mockApi({
      [`GET ${base}`]: () => ({ body: draftEvent }),
      [`GET ${base}/registration-types`]: () => ({ body: [] }),
      [`GET ${base}/registration-questions`]: () => ({ body: questions }),
      [`POST ${base}/registration-questions`]: (body) => {
        sent.push(body);
        questions.push(question);
        return { status: 201, body: question };
      },
    });
    const user = userEvent.setup();
    renderApp(`/organizer/events/${draftEvent.id}/registration`, organizer);

    await user.click(await screen.findByRole('button', { name: 'Add question' }));
    const dialog = screen.getByRole('dialog', { name: 'New question' });
    await user.type(within(dialog).getByLabelText('Question'), 'Any dietary restrictions?');
    await user.click(within(dialog).getByRole('switch', { name: 'Required' }));
    await user.click(within(dialog).getByRole('button', { name: 'Add question' }));

    expect(await screen.findByText('Any dietary restrictions?')).toBeInTheDocument();
    expect(sent).toEqual([{
      questionText: 'Any dietary restrictions?',
      questionType: 'TEXT',
      required: true,
      sortOrder: 0,
      active: true,
    }]);
  });
});
