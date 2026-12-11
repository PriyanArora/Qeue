import { afterEach, describe, expect, it, vi } from 'vitest';
import { organizerApi, setToken, TOKEN_KEY, UNAUTHORIZED_EVENT } from '@/lib/api';

afterEach(() => setToken(null));

describe('CSV export', () => {
  it('returns the file as a blob with the bearer token', async () => {
    setToken('jwt');
    const fetchMock = vi.fn<typeof fetch>(() =>
      Promise.resolve(new Response('email\na@b.c\n', { headers: { 'Content-Type': 'text/csv' } })),
    );
    vi.stubGlobal('fetch', fetchMock);

    const blob = await organizerApi.exportRegistrationsCsv('e1');

    expect(await blob.text()).toBe('email\na@b.c\n');
    const [path, init] = fetchMock.mock.calls[0] ?? [];
    expect(path).toBe('/api/organizer/events/e1/registrations/export.csv');
    expect(init?.headers).toMatchObject({ Authorization: 'Bearer jwt' });
  });

  it('surfaces the server message and signs out on 401', async () => {
    setToken('expired');
    const onUnauthorized = vi.fn();
    window.addEventListener(UNAUTHORIZED_EVENT, onUnauthorized);
    vi.stubGlobal(
      'fetch',
      vi.fn<typeof fetch>(() =>
        Promise.resolve(new Response(JSON.stringify({ status: 401, detail: 'Token expired.' }), { status: 401 })),
      ),
    );

    await expect(organizerApi.exportRegistrationsCsv('e1')).rejects.toThrow('Token expired.');

    expect(localStorage.getItem(TOKEN_KEY)).toBeNull();
    expect(onUnauthorized).toHaveBeenCalledOnce();
    window.removeEventListener(UNAUTHORIZED_EVENT, onUnauthorized);
  });
});

describe('route params', () => {
  it('are percent-encoded so an id cannot change the path', async () => {
    const fetchMock = vi.fn<typeof fetch>(() =>
      Promise.resolve(new Response('[]', { headers: { 'Content-Type': 'application/json' } })),
    );
    vi.stubGlobal('fetch', fetchMock);

    await organizerApi.speakers('a/../b?x=1');

    const [path] = fetchMock.mock.calls[0] ?? [];
    expect(path).toBe('/api/organizer/events/a%2F..%2Fb%3Fx%3D1/speakers');
  });
});
