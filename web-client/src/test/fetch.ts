import { vi } from 'vitest';

export interface Reply {
  status?: number;
  body?: unknown;
}

/** Handlers keyed by "METHOD /path"; each gets the parsed JSON request body. */
export type Routes = Record<string, (body: unknown) => Reply>;

let routes: Routes = {};
let unmockedCalls: string[] = [];

function requestUrl(input: RequestInfo | URL): string {
  if (typeof input === 'string') {
    return input;
  }

  return input instanceof URL ? input.href : input.url;
}

function replyFor(key: string, init?: RequestInit): Response {
  const handler = routes[key];

  if (!handler) {
    unmockedCalls.push(key);
    throw new Error(`Unmocked ${key}`);
  }

  const reply = handler(typeof init?.body === 'string' ? JSON.parse(init.body) : undefined);
  const body = reply.body === undefined ? null : JSON.stringify(reply.body);
  return new Response(body, { status: reply.status ?? 200, headers: { 'Content-Type': 'application/json' } });
}

/** Replaces global fetch with a fake server that knows only the routes a test adds. */
export function installFetchMock() {
  routes = {};
  unmockedCalls = [];
  const fetchMock = vi.fn<typeof fetch>((input, init) => {
    const key = `${init?.method ?? 'GET'} ${requestUrl(input)}`;
    return Promise.resolve().then(() => replyFor(key, init));
  });
  vi.stubGlobal('fetch', fetchMock);
}

/** Adds routes to the fake server for the current test. */
export function mockApi(added: Routes) {
  Object.assign(routes, added);
}

/** Fails with every fetch the test did not mock, then forgets them. */
export function assertNoUnmockedFetch() {
  const calls = unmockedCalls;
  unmockedCalls = [];

  if (calls.length > 0) {
    throw new Error(`Unmocked fetch calls: ${calls.join(', ')}`);
  }
}
