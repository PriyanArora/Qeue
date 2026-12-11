import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import type { Analytics } from '@/lib/types';
import { event, organizer, renderApp } from '@/test/app';
import { mockApi } from '@/test/fetch';

const base = `/api/organizer/events/${event.id}`;

const analytics: Analytics = {
  capacity: 100,
  confirmedRegistrations: 12,
  cancelledRegistrations: 1,
  availableSeats: 88,
  checkIns: 4,
  noShows: 8,
  registrationTypeBreakdown: [],
};

describe('organizer overview', () => {
  it('overviewLoadErrorShowsRetryNotADash (ERR15)', async () => {
    let typesFail = true;
    mockApi({
      [`GET ${base}`]: () => ({ body: event }),
      [`GET ${base}/registration-types`]: () =>
        typesFail ? { status: 503, body: { status: 503, detail: 'Types are down.' } } : { body: [] },
      [`GET ${base}/registration-questions`]: () => ({ body: [] }),
      [`GET ${base}/speakers`]: () => ({ body: [] }),
      [`GET ${base}/sessions`]: () => ({ body: [] }),
      [`GET ${base}/surveys`]: () => ({ body: [] }),
      [`GET ${base}/analytics`]: () => ({ body: analytics }),
    });
    const user = userEvent.setup();
    renderApp(`/organizer/events/${event.id}`, organizer);

    const alert = await screen.findByRole('alert');
    expect(within(alert).getByText('Types are down.')).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: /Registration types/ })).not.toBeInTheDocument();

    typesFail = false;
    await user.click(within(alert).getByRole('button', { name: 'Retry' }));

    const types = await screen.findByRole('link', { name: /Registration types/ });
    expect(within(types).getByText('0')).toBeInTheDocument();
  });
});
