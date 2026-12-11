import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { event, pageOf, renderApp } from '@/test/app';
import { mockApi } from '@/test/fetch';

const laterEvent = { ...event, id: 'e2', title: 'Autumn Forum' };
// The banner placeholder repeats the title, so match the card title only
const CARD_TITLE = { selector: '[data-slot="card-title"]' };

describe('browse events', () => {
  it('browseLoadsTheNextPage (CAP27)', async () => {
    mockApi({
      'GET /api/events?page=0': () => ({ body: pageOf([event], 0, 2) }),
      'GET /api/events?page=1': () => ({ body: pageOf([laterEvent], 1, 2) }),
    });
    const user = userEvent.setup();
    renderApp('/events');

    expect(await screen.findByText(event.title, CARD_TITLE)).toBeInTheDocument();
    expect(screen.queryByText(laterEvent.title, CARD_TITLE)).not.toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Load more' }));

    expect(await screen.findByText(laterEvent.title, CARD_TITLE)).toBeInTheDocument();
    expect(screen.getByText(event.title, CARD_TITLE)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Load more' })).not.toBeInTheDocument();
  });
});
