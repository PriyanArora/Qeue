import { cleanup, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import type { EventSummary } from '@/lib/types';
import { event, pageOf, renderApp } from '@/test/app';
import { mockApi } from '@/test/fetch';

const laterEvent = { ...event, id: 'e2', title: 'Autumn Forum' };
// The banner placeholder repeats the title, so match the card title only
const CARD_TITLE = { selector: '[data-slot="card-title"]' };

const summit: EventSummary = { ...event, id: 'e1', title: 'Spring Summit', category: 'Tech', eventFormat: 'ONLINE' };
const gala: EventSummary = { ...event, id: 'e2', title: 'Summer Gala', category: 'Music', eventFormat: 'ONLINE' };
const meetup: EventSummary = { ...event, id: 'e3', title: 'Tech Meetup', category: 'Tech', eventFormat: 'IN_PERSON' };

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

  it('browseFiltersSurviveReload (WEB8)', async () => {
    mockApi({ 'GET /api/events?page=0': () => ({ body: pageOf([summit, gala, meetup]) }) });
    const user = userEvent.setup();
    const router = renderApp('/events');

    await user.selectOptions(await screen.findByLabelText('Filter by format'), 'ONLINE');
    await user.selectOptions(screen.getByLabelText('Filter by category'), 'Tech');
    await user.type(screen.getByLabelText('Search events'), 'sum');

    const address = `${router.state.location.pathname}${router.state.location.search}`;
    expect(new URLSearchParams(router.state.location.search)).toEqual(new URLSearchParams('format=ONLINE&category=Tech&q=sum'));
    expect(router.state.historyAction).not.toBe('PUSH');

    cleanup();
    renderApp(address);

    const main = await screen.findByRole('main');
    expect(await within(main).findByText('1 event')).toBeInTheDocument();
    expect(within(main).getAllByText('Spring Summit').length).toBeGreaterThan(0);
    expect(within(main).queryAllByText(/Summer Gala|Tech Meetup/)).toHaveLength(0);
    expect(screen.getByLabelText('Search events')).toHaveValue('sum');
    expect(screen.getByLabelText('Filter by format')).toHaveValue('ONLINE');
    expect(screen.getByLabelText('Filter by category')).toHaveValue('Tech');
  });
});
