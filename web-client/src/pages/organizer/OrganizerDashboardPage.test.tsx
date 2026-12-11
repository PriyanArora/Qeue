import { screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { organizer, renderApp } from '@/test/app';
import { mockApi } from '@/test/fetch';

const FIRST_STAT = 'All events';
const STAT_LABELS = [FIRST_STAT, 'Published', 'Drafts', 'Total capacity'];

describe('organizer dashboard', () => {
  it('dashboardShowsDashNotZeroWhileLoading (ERR15)', async () => {
    mockApi({ 'GET /api/organizer/events?size=100&page=0': () => new Promise(() => {}) });
    renderApp('/organizer', organizer);

    await screen.findByText(FIRST_STAT);

    for (const label of STAT_LABELS) {
      expect(screen.getByText(label).nextElementSibling).toHaveTextContent('-');
    }

    expect(screen.queryByText('0')).not.toBeInTheDocument();
  });
});
