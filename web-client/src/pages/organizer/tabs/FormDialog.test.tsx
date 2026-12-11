import { fireEvent, screen, waitFor } from '@testing-library/react';
import userEvent, { type UserEvent } from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { draftEvent, organizer, renderApp } from '@/test/app';
import { mockApi } from '@/test/fetch';

const BASE = `/api/organizer/events/${draftEvent.id}`;
const PAGE = `/organizer/events/${draftEvent.id}`;

interface DialogCase {
  dialog: string;
  section: string;
  open: string;
  postKey: string;
  fill: (user: UserEvent) => Promise<void>;
  lastField: string;
}

const DIALOGS: DialogCase[] = [
  {
    dialog: 'registration type',
    section: 'registration',
    open: 'Add type',
    postKey: `POST ${BASE}/registration-types`,
    fill: async (user) => {
      await user.type(screen.getByLabelText('Name'), 'General');
      await user.clear(screen.getByLabelText('Capacity'));
      await user.type(screen.getByLabelText('Capacity'), '10');
    },
    lastField: 'Name',
  },
  {
    dialog: 'question',
    section: 'registration',
    open: 'Add question',
    postKey: `POST ${BASE}/registration-questions`,
    fill: async (user) => {
      await user.type(screen.getByLabelText('Question'), 'Diet?');
    },
    lastField: 'Question',
  },
  {
    dialog: 'speaker',
    section: 'agenda',
    open: 'Add speaker',
    postKey: `POST ${BASE}/speakers`,
    fill: async (user) => {
      await user.type(screen.getByLabelText('Name'), 'Grace Hopper');
    },
    lastField: 'Name',
  },
  {
    dialog: 'session',
    section: 'agenda',
    open: 'Add session',
    postKey: `POST ${BASE}/sessions`,
    fill: async (user) => {
      await user.type(screen.getByLabelText('Title'), 'Opening talk');
      fireEvent.change(screen.getByLabelText('Starts at'), { target: { value: '2099-06-20T10:00' } });
      fireEvent.change(screen.getByLabelText('Ends at'), { target: { value: '2099-06-20T11:00' } });
    },
    lastField: 'Title',
  },
  {
    dialog: 'survey',
    section: 'surveys',
    open: 'Create survey',
    postKey: `POST ${BASE}/surveys`,
    fill: async (user) => {
      await user.type(screen.getByLabelText('Question 1'), 'How was it?');
      await user.type(screen.getByLabelText('Survey title'), 'Feedback');
    },
    lastField: 'Survey title',
  },
];

function mockEventLists() {
  mockApi({
    [`GET ${BASE}`]: () => ({ body: draftEvent }),
    [`GET ${BASE}/registration-types`]: () => ({ body: [] }),
    [`GET ${BASE}/registration-questions`]: () => ({ body: [] }),
    [`GET ${BASE}/speakers`]: () => ({ body: [] }),
    [`GET ${BASE}/sessions`]: () => ({ body: [] }),
    [`GET ${BASE}/surveys`]: () => ({ body: [] }),
  });
}

describe('organizer form dialogs', () => {
  it.each(DIALOGS)('dialogSubmitsOnEnter $dialog (WEB13)', async ({ section, open, postKey, fill, lastField }) => {
    mockEventLists();
    const posted: unknown[] = [];
    mockApi({
      [postKey]: (body) => {
        posted.push(body);
        return { status: 201, body: { id: 'new-1' } };
      },
    });
    const user = userEvent.setup();
    renderApp(`${PAGE}/${section}`, organizer);

    await user.click(await screen.findByRole('button', { name: open }));
    await screen.findByRole('dialog');
    await fill(user);
    await user.type(screen.getByLabelText(lastField), '{Enter}');

    await waitFor(() => expect(posted).toHaveLength(1));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
  });

  it('requiredFieldBlocksDialogSubmit (WEB13)', async () => {
    mockEventLists();
    const user = userEvent.setup();
    renderApp(`${PAGE}/agenda`, organizer);

    await user.click(await screen.findByRole('button', { name: 'Add speaker' }));
    await screen.findByRole('dialog');
    await user.type(screen.getByLabelText('Title'), 'Admiral{Enter}');

    // Native validation stops the submit, so the save never runs its own empty-name toast
    expect(screen.getByRole('dialog')).toBeInTheDocument();
    expect(screen.getByLabelText('Name')).toBeInvalid();
    expect(screen.queryByText('Name is required.')).not.toBeInTheDocument();
  });
});
