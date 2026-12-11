import { vi } from 'vitest';

interface Reply {
  status?: number;
  body?: unknown;
  headers?: Record<string, string>;
}

/** Handlers keyed by "METHOD /path?query", each given the parsed JSON request body. */
export type Routes = Record<string, (body: unknown) => Reply | Promise<Reply>>;

let routes: Routes = {};
let unmockedCalls: string[] = [];

async function replyFor(key: string, bodyText: string): Promise<Response> {
  const handler = routes[key];

  if (!handler) {
    unmockedCalls.push(key);
    throw new Error(`Unmocked ${key}`);
  }

  const reply = await handler(bodyText ? JSON.parse(bodyText) : undefined);
  const body = reply.body === undefined ? null : JSON.stringify(reply.body);
  return new Response(body, { status: reply.status ?? 200, headers: { 'Content-Type': 'application/json', ...reply.headers } });
}

/** The "METHOD /path?query" key and body text of a fetch call. */
async function describeCall(input: RequestInfo | URL, init?: RequestInit): Promise<[string, string]> {
  if (input instanceof Request) {
    const url = new URL(input.url);
    return [`${input.method} ${url.pathname}${url.search}`, await input.clone().text()];
  }

  const url = typeof input === 'string' ? input : input.href;
  return [`${init?.method ?? 'GET'} ${url}`, typeof init?.body === 'string' ? init.body : ''];
}

/** Replaces global fetch with a fake server that knows only the routes a test adds. */
export function installFetchMock() {
  routes = {};
  unmockedCalls = [];
  const fetchMock = vi.fn<typeof fetch>(async (input, init) => {
    const [key, bodyText] = await describeCall(input, init);
    return replyFor(key, bodyText);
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
