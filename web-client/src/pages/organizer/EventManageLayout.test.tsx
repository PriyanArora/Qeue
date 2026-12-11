import { screen, within } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { EVENT_TABS } from '@/paths';
import { event, organizer, renderApp } from '@/test/app';
import { mockApi } from '@/test/fetch';

const BASE = `/api/organizer/events/${event.id}`;

describe('event sections', () => {
  it('eventSectionsAreLinksWithCurrentPage (WEB14)', async () => {
    mockApi({
      [`GET ${BASE}`]: () => ({ body: event }),
      [`GET ${BASE}/speakers`]: () => ({ body: [] }),
      [`GET ${BASE}/sessions`]: () => ({ body: [] }),
    });
    renderApp(`/organizer/events/${event.id}/agenda`, organizer);

    const sections = await screen.findByRole('navigation', { name: 'Event sections' });
    const links = within(sections).getAllByRole('link');

    expect(links.map((link) => link.textContent)).toEqual(Object.values(EVENT_TABS).map(({ label }) => label));
    expect(links.filter((link) => link.getAttribute('aria-current') === 'page').map((link) => link.textContent)).toEqual(['Agenda']);
    expect(screen.queryAllByRole('tab')).toHaveLength(0);
  });

  it('endedEventOffersNoCancel (CXL14)', async () => {
    const ended = { ...event, startsAt: '2020-03-01T18:00:00Z', endsAt: '2020-03-01T20:00:00Z' };
    mockApi({
      [`GET ${BASE}`]: () => ({ body: ended }),
      [`GET ${BASE}/speakers`]: () => ({ body: [] }),
      [`GET ${BASE}/sessions`]: () => ({ body: [] }),
    });
    renderApp(`/organizer/events/${event.id}/agenda`, organizer);

    expect(await screen.findByRole('link', { name: 'View public page' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Cancel event' })).not.toBeInTheDocument();
  });
});
