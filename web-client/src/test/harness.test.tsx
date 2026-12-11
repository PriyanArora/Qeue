import { screen, within } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { attendee, pageOf, renderApp } from '@/test/app';
import { assertNoUnmockedFetch, mockApi } from '@/test/fetch';

describe('test harness', () => {
  it('fails the test on a fetch nobody mocked (WEB2)', async () => {
    await expect(fetch('/api/nothing')).rejects.toThrow('Unmocked GET /api/nothing');

    expect(() => assertNoUnmockedFetch()).toThrow('GET /api/nothing');
  });

  it('renderApp signs in the user it is given (WEB2)', async () => {
    mockApi({ 'GET /api/me/registrations?page=0': () => ({ body: pageOf([]) }) });
    renderApp('/my/registrations', attendee);

    expect(await within(await screen.findByRole('banner')).findByText(attendee.displayName)).toBeInTheDocument();
  });
});
