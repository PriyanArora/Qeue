import createClient, { type Middleware } from 'openapi-fetch';
import createQueryHooks from 'openapi-react-query';
import type { Event as EventApi, Identity, Registration as RegistrationApi } from '@/lib/api-types';
import type { PageMetadata, ProblemDetail } from '@/lib/types';

export const TOKEN_KEY = 'qeue.token';

/** Window event fired after a 401 clears the stored token. */
export const UNAUTHORIZED_EVENT = 'qeue:unauthorized';

export function getToken(): string | null {
  return localStorage.getItem(TOKEN_KEY);
}

export function setToken(token: string | null): void {
  if (token) {
    localStorage.setItem(TOKEN_KEY, token);
  } else {
    localStorage.removeItem(TOKEN_KEY);
  }
}

/** Error thrown for non-2xx responses, carrying the ProblemDetail `detail` and `fields`. */
export class ApiError extends Error {
  status: number;
  fields?: Record<string, string>;

  constructor(status: number, message: string, fields?: Record<string, string>) {
    super(message);
    this.name = 'ApiError';
    this.status = status;
    this.fields = fields;
  }
}

type Paths = Identity.paths & EventApi.paths & RegistrationApi.paths;

const UNEXPECTED_RESPONSE = 'The server sent an unexpected response. Try again.';
const NETWORK_ERROR = 'Could not reach the server. Check your connection and try again.';
const REQUEST_ID_HEADER = 'X-Request-ID';
const FIRST_SERVER_ERROR = 500;

/** Maps every non-2xx to ApiError, a failed fetch to status 0 and a non-JSON 2xx JSON call to an error. */
const problemMiddleware: Middleware = {
  async onResponse({ response, options }) {
    if (!response.ok) {
      const body: unknown = await response.json().catch(() => null);
      const problem: Partial<ProblemDetail> = typeof body === 'object' && body !== null ? body : {};
      const detail = problem.detail || defaultMessage(response.status);
      throw new ApiError(response.status, withRequestId(detail, response), problem.fields);
    }

    const text = options.parseAs === 'json' ? await response.clone().text() : '';

    if (text) {
      try {
        JSON.parse(text);
      } catch {
        throw new ApiError(response.status, UNEXPECTED_RESPONSE);
      }
    }

    return undefined;
  },
  onError({ request }) {
    // An aborted call keeps its own error so callers can tell it apart.
    return request.signal.aborted ? undefined : new ApiError(0, NETWORK_ERROR);
  },
};

/** Sends the stored token and signs out when a signed-in call gets a 401. */
const authMiddleware: Middleware = {
  onRequest({ request }) {
    const token = getToken();

    if (token) {
      request.headers.set('Authorization', `Bearer ${token}`);
    }

    return request;
  },
  onResponse({ request, response }) {
    if (response.status === 401 && request.headers.has('Authorization')) {
      setToken(null);
      window.dispatchEvent(new Event(UNAUTHORIZED_EVENT));
    }

    return undefined;
  },
};

// The global fetch is read per call so the test stub, installed after start-up, is used.
const CLIENT_OPTIONS = { baseUrl: window.location.origin, fetch: (request: Request) => fetch(request) };

/** Client for the operations the contract marks `security: []`: it never sends a token. */
export const publicClient = createClient<Paths>(CLIENT_OPTIONS);

/** Client for signed-in calls: it adds the bearer token. */
export const client = createClient<Paths>(CLIENT_OPTIONS);

publicClient.use(problemMiddleware);
// onResponse runs last-registered first, so the 401 sign-out runs before the error is thrown.
client.use(problemMiddleware, authMiddleware);

export const publicApi = createQueryHooks(publicClient);
export const api = createQueryHooks(client);

/** The page after `page`, or undefined once the last page is loaded. */
function nextPage({ page }: { page: PageMetadata }): number | undefined {
  const next = page.number + 1;
  return next < page.totalPages ? next : undefined;
}

/** Infinite query options every paged list shares: pages count from 0 in the `page` param. */
export const PAGED_LIST = { pageParamName: 'page', initialPageParam: 0, getNextPageParam: nextPage };

/** Message to show for a failed call: the server's own text for ApiError, else `fallback`. */
export function errorMessage(err: unknown, fallback: string): string {
  return err instanceof ApiError ? err.message : fallback;
}

// ponytail: browser errors are not reported until a log sink exists, so a 5xx shows the id to quote instead
function withRequestId(detail: string, response: Response): string {
  const requestId = response.headers.get(REQUEST_ID_HEADER);

  if (response.status < FIRST_SERVER_ERROR || !requestId) {
    return detail;
  }

  return `${detail} Request ID: ${requestId}`;
}

function defaultMessage(status: number): string {
  switch (status) {
    case 400:
      return 'Please check the form and try again.';
    case 401:
      return 'Please sign in to continue.';
    case 403:
      return "You don't have permission to do that.";
    case 404:
      return 'Not found.';
    case 409:
      return 'That conflicts with an existing record.';
    case 429:
      return 'Too many attempts. Wait a minute and try again.';
    default:
      return `Request failed (${status}).`;
  }
}
