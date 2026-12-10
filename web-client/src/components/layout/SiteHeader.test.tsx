import { screen, within } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { mockApi, renderApp } from '../../test/app';

describe('site header', () => {
  it('marks the nav link of the current page as active', async () => {
    mockApi({ 'GET /api/events': () => ({ body: [] }) });
    renderApp('/events');

    const link = within(await screen.findByRole('banner')).getByText('Browse events');
    expect(link).toHaveAttribute('data-active');
  });
});
