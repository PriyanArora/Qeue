import { screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { renderApp } from '@/test/app';

describe('routes', () => {
  it('unknownPathShowsNotFoundAtSameAddress (WEB4)', async () => {
    const router = renderApp('/no-such-page');

    expect(await screen.findByText('Page not found')).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/no-such-page');
  });
});
