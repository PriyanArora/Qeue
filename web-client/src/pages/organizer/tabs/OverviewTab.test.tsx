import { screen, within } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { event, mockApi, organizer, renderApp } from '../../../test/app';

const base = `/api/organizer/events/${event.id}`;

describe('organizer overview', () => {
  it('shows - instead of 0 for a checklist count whose request failed', async () => {
    mockApi({
      'GET /api/auth/me': () => ({ body: organizer }),
      [`GET ${base}`]: () => ({ body: event }),
      [`GET ${base}/registration-types`]: () => ({ status: 503, body: { status: 503, detail: 'Types are down.' } }),
      [`GET ${base}/registration-questions`]: () => ({ body: [] }),
      [`GET ${base}/speakers`]: () => ({ body: [] }),
      [`GET ${base}/sessions`]: () => ({ body: [] }),
      [`GET ${base}/surveys`]: () => ({ body: [] }),
    });
    renderApp(`/organizer/events/${event.id}`, organizer);

    const questions = await screen.findByRole('link', { name: /Registration questions/ });
    expect(await within(questions).findByText('0')).toBeInTheDocument();
    const types = screen.getByRole('link', { name: /Registration types/ });
    expect(within(types).getByText('-')).toBeInTheDocument();
    expect(within(types).queryByText('0')).not.toBeInTheDocument();
  });
});
