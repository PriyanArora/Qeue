import { afterEach, describe, expect, it, vi } from 'vitest';
import { client, publicClient, setToken, TOKEN_KEY, UNAUTHORIZED_EVENT } from '@/lib/api';

afterEach(() => setToken(null));

/** Stubs fetch with one reply and returns the stub, whose calls hold the Request sent. */
function stubFetch(reply: () => Response) {
  const fetchMock = vi.fn<typeof fetch>(() => Promise.resolve(reply()));
  vi.stubGlobal('fetch', fetchMock);
  return fetchMock;
}

function sentRequest(fetchMock: ReturnType<typeof stubFetch>): Request {
  const [request] = fetchMock.mock.calls[0] ?? [];

  if (!(request instanceof Request)) {
    throw new Error('fetch was not called with a Request');
  }

  return request;
}

const JSON_HEADERS = { 'Content-Type': 'application/json' };
const CSV_PATH = '/api/organizer/events/{eventId}/registrations/export.csv';

describe('API client', () => {
  it('returns the CSV export as a blob with the bearer token (WEB3)', async () => {
    setToken('jwt');
    const fetchMock = stubFetch(() => new Response('email\na@b.c\n', { headers: { 'Content-Type': 'text/csv' } }));

    const { data } = await client.GET(CSV_PATH, { params: { path: { eventId: 'e1' } }, parseAs: 'blob' });

    expect(await data?.text()).toBe('email\na@b.c\n');
    const request = sentRequest(fetchMock);
    expect(new URL(request.url).pathname).toBe('/api/organizer/events/e1/registrations/export.csv');
    expect(request.headers.get('Authorization')).toBe('Bearer jwt');
  });

  it('surfaces the server message and signs out on a 401 to a signed-in call (WEB3)', async () => {
    setToken('expired');
    const onUnauthorized = vi.fn();
    window.addEventListener(UNAUTHORIZED_EVENT, onUnauthorized);
    stubFetch(() => new Response(JSON.stringify({ status: 401, detail: 'Token expired.' }), { status: 401, headers: JSON_HEADERS }));

    await expect(client.GET(CSV_PATH, { params: { path: { eventId: 'e1' } }, parseAs: 'blob' })).rejects.toThrow('Token expired.');

    expect(localStorage.getItem(TOKEN_KEY)).toBeNull();
    expect(onUnauthorized).toHaveBeenCalledOnce();
    window.removeEventListener(UNAUTHORIZED_EVENT, onUnauthorized);
  });

  it('percent-encodes route params so an id cannot change the path (WEB3)', async () => {
    const fetchMock = stubFetch(() => new Response('[]', { headers: JSON_HEADERS }));

    await client.GET('/api/organizer/events/{eventId}/speakers', { params: { path: { eventId: 'a/../b?x=1' } } });

    expect(new URL(sentRequest(fetchMock).url).pathname).toBe('/api/organizer/events/a%2F..%2Fb%3Fx%3D1/speakers');
  });

  it('publicCallSendsNoToken (WEB3)', async () => {
    setToken('jwt');
    const fetchMock = stubFetch(() => new Response('[]', { headers: JSON_HEADERS }));

    await publicClient.GET('/api/events');

    expect(sentRequest(fetchMock).headers.has('Authorization')).toBe(false);
  });

  it('rejects a 2xx JSON call whose body is not JSON (WEB3)', async () => {
    stubFetch(() => new Response('<html></html>', { headers: { 'Content-Type': 'text/html' } }));

    await expect(publicClient.GET('/api/events')).rejects.toThrow('The server sent an unexpected response. Try again.');
  });

  it('serverErrorWithoutRequestIdShowsDetailAlone (ERR14)', async () => {
    stubFetch(() => new Response(JSON.stringify({ status: 502, detail: 'Bad gateway.' }), { status: 502, headers: JSON_HEADERS }));

    await expect(publicClient.GET('/api/events')).rejects.toThrow(/^Bad gateway\.$/);
  });

  it('clientErrorNeverShowsRequestId (ERR14)', async () => {
    const headers = { ...JSON_HEADERS, 'X-Request-ID': 'req-409' };
    stubFetch(() => new Response(JSON.stringify({ status: 409, detail: 'Sold out.' }), { status: 409, headers }));

    await expect(publicClient.GET('/api/events')).rejects.toThrow(/^Sold out\.$/);
  });

  it('unknownPathFailsTypeCheck (WEB3)', () => {
    // @ts-expect-error the contract has no such path, so tsc -b fails if it ever type-checks
    const callUnknownPath = () => client.GET('/api/no-such-path');

    expect(callUnknownPath).toBeTypeOf('function');
  });
});
