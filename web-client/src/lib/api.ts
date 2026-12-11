import createClient, { type Middleware } from 'openapi-fetch';
import createQueryHooks from 'openapi-react-query';
import type { Event as EventApi, Identity, Registration as RegistrationApi } from '@/lib/api-types';
import type {
  Analytics,
  AuthResponse,
  CheckInResponse,
  EventDetail,
  EventRequest,
  EventSummary,
  Registration,
  RegistrationListParams,
  RegistrationQuestion,
  RegistrationQuestionRequest,
  RegistrationRequest,
  RegistrationType,
  RegistrationTypeRequest,
  Role,
  Session,
  SessionRequest,
  Speaker,
  SpeakerRequest,
  Survey,
  SurveyRequest,
  SurveySubmission,
  SurveySubmissionRequest,
  Ticket,
  User,
} from '@/lib/types';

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

/** RFC 9457 error body from the gateway and services, where `fields` maps form field to message. */
interface ProblemDetail {
  detail?: string;
  fields?: Record<string, string>;
}

interface RequestOptions {
  method?: string;
  body?: unknown;
  auth?: boolean;
  signal?: AbortSignal;
  responseType?: 'json' | 'blob';
}

async function request<T>(url: string, options: RequestOptions = {}): Promise<T> {
  const { method = 'GET', body, auth = true, signal, responseType = 'json' } = options;
  const headers: Record<string, string> = {};

  if (body !== undefined) {
    headers['Content-Type'] = 'application/json';
  }

  const token = getToken();

  if (auth && token) {
    headers['Authorization'] = `Bearer ${token}`;
  }

  let response: Response;

  try {
    response = await fetch(url, {
      method,
      headers,
      body: body !== undefined ? JSON.stringify(body) : undefined,
      signal,
    });
  } catch (err) {
    if ((err as Error).name === 'AbortError') {
      throw err;
    }

    throw new ApiError(0, 'Network error. Is the gateway running?');
  }

  if (response.status === 204) {
    return undefined as T;
  }

  if (responseType === 'blob' && response.ok) {
    return (await response.blob()) as T;
  }

  const text = await response.text();
  const data = text ? parseJsonResponse(text, response) : null;

  if (!response.ok) {
    // Expired/invalid session: drop the token and tell AuthProvider so the UI
    // flips to logged-out instead of every call failing 401 until a reload.
    if (response.status === 401 && auth && token) {
      setToken(null);
      window.dispatchEvent(new Event(UNAUTHORIZED_EVENT));
    }

    const problem: ProblemDetail = data && typeof data === 'object' ? data : {};
    throw new ApiError(
      response.status,
      problem.detail || defaultMessage(response.status),
      problem.fields,
    );
  }

  return data as T;
}

type Paths = Identity.paths & EventApi.paths & RegistrationApi.paths;
type Problem = Partial<EventApi.components['schemas']['ProblemDetail']>;

const UNEXPECTED_RESPONSE = 'Unexpected response from API. Check the /api proxy configuration.';
const NETWORK_ERROR = 'Network error. Is the gateway running?';

/** Maps every non-2xx to ApiError, a failed fetch to status 0 and a non-JSON 2xx JSON call to an error. */
const problemMiddleware: Middleware = {
  async onResponse({ response, options }) {
    if (!response.ok) {
      const body: unknown = await response.json().catch(() => null);
      const problem: Problem = typeof body === 'object' && body !== null ? body : {};
      throw new ApiError(response.status, problem.detail || defaultMessage(response.status), problem.fields);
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

/** Message to show for a failed call: the server's own text for ApiError, else `fallback`. */
export function errorMessage(err: unknown, fallback: string): string {
  return err instanceof ApiError ? err.message : fallback;
}

function parseJsonResponse(text: string, response: Response): unknown {
  try {
    return JSON.parse(text);
  } catch {
    if (response.ok) {
      throw new ApiError(
        response.status,
        'Unexpected response from API. Check the /api proxy configuration.',
      );
    }

    return text;
  }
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

/** Tagged template for URL paths: percent-encodes every interpolated route param. */
function path(strings: TemplateStringsArray, ...params: string[]): string {
  return String.raw({ raw: strings }, ...params.map(encodeURIComponent));
}

function qs(params: Record<string, string | undefined>): string {
  const entries = Object.entries(params).filter(([, v]) => v != null && v !== '');

  if (entries.length === 0) {
    return '';
  }

  return '?' + new URLSearchParams(entries as [string, string][]).toString();
}

// ---------------------------------------------------------------- auth
export const authApi = {
  register: (body: {
    email: string;
    password: string;
    displayName: string;
    role: Role;
  }) => request<AuthResponse>('/api/auth/register', { method: 'POST', body, auth: false }),

  login: (body: { email: string; password: string }) =>
    request<AuthResponse>('/api/auth/login', { method: 'POST', body, auth: false }),

  me: (signal?: AbortSignal) => request<User>('/api/auth/me', { signal }),
};

// ---------------------------------------------------------- public events
export const eventsApi = {
  listPublished: (signal?: AbortSignal) =>
    request<EventSummary[]>('/api/events', { auth: false, signal }),

  get: (eventId: string, signal?: AbortSignal) =>
    request<EventDetail>(path`/api/events/${eventId}`, { auth: false, signal }),

  questions: (eventId: string, signal?: AbortSignal) =>
    request<RegistrationQuestion[]>(path`/api/events/${eventId}/registration-questions`, {
      auth: false,
      signal,
    }),

  types: (eventId: string, signal?: AbortSignal) =>
    request<RegistrationType[]>(path`/api/events/${eventId}/registration-types`, {
      auth: false,
      signal,
    }),

  speakers: (eventId: string, signal?: AbortSignal) =>
    request<Speaker[]>(path`/api/events/${eventId}/speakers`, { auth: false, signal }),

  sessions: (eventId: string, signal?: AbortSignal) =>
    request<Session[]>(path`/api/events/${eventId}/sessions`, { auth: false, signal }),

  activeSurvey: (eventId: string, signal?: AbortSignal) =>
    request<Survey>(path`/api/events/${eventId}/surveys/active`, { auth: false, signal }),
};

// -------------------------------------------------- attendee registrations
export const registrationsApi = {
  register: (eventId: string, body: RegistrationRequest) =>
    request<Registration>(path`/api/events/${eventId}/registrations`, { method: 'POST', body }),

  cancel: (registrationId: string) =>
    request<Registration>(path`/api/registrations/${registrationId}/cancel`, { method: 'POST' }),

  mine: (signal?: AbortSignal) =>
    request<Registration[]>('/api/me/registrations', { signal }),

  ticket: (registrationId: string, signal?: AbortSignal) =>
    request<Ticket>(path`/api/me/registrations/${registrationId}/ticket`, { signal }),

  submitSurvey: (eventId: string, surveyId: string, body: SurveySubmissionRequest) =>
    request<SurveySubmission>(path`/api/events/${eventId}/surveys/${surveyId}/responses`, {
      method: 'POST',
      body,
    }),
};

// -------------------------------------------------------------- organizer
export const organizerApi = {
  listEvents: (signal?: AbortSignal) =>
    request<EventSummary[]>('/api/organizer/events', { signal }),

  getEvent: (eventId: string, signal?: AbortSignal) =>
    request<EventDetail>(path`/api/organizer/events/${eventId}`, { signal }),

  createEvent: (body: EventRequest) =>
    request<EventDetail>('/api/organizer/events', { method: 'POST', body }),

  updateEvent: (eventId: string, body: EventRequest) =>
    request<EventDetail>(path`/api/organizer/events/${eventId}`, { method: 'PUT', body }),

  publish: (eventId: string) =>
    request<EventDetail>(path`/api/organizer/events/${eventId}/publish`, { method: 'POST' }),

  cancel: (eventId: string) =>
    request<EventDetail>(path`/api/organizer/events/${eventId}/cancel`, { method: 'POST' }),

  // questions
  questions: (eventId: string, signal?: AbortSignal) =>
    request<RegistrationQuestion[]>(path`/api/organizer/events/${eventId}/registration-questions`, {
      signal,
    }),
  createQuestion: (eventId: string, body: RegistrationQuestionRequest) =>
    request<RegistrationQuestion>(path`/api/organizer/events/${eventId}/registration-questions`, {
      method: 'POST',
      body,
    }),
  updateQuestion: (eventId: string, questionId: string, body: RegistrationQuestionRequest) =>
    request<RegistrationQuestion>(
      path`/api/organizer/events/${eventId}/registration-questions/${questionId}`,
      { method: 'PUT', body },
    ),

  // types
  types: (eventId: string, signal?: AbortSignal) =>
    request<RegistrationType[]>(path`/api/organizer/events/${eventId}/registration-types`, { signal }),
  createType: (eventId: string, body: RegistrationTypeRequest) =>
    request<RegistrationType>(path`/api/organizer/events/${eventId}/registration-types`, {
      method: 'POST',
      body,
    }),
  updateType: (eventId: string, typeId: string, body: RegistrationTypeRequest) =>
    request<RegistrationType>(path`/api/organizer/events/${eventId}/registration-types/${typeId}`, {
      method: 'PUT',
      body,
    }),

  // speakers
  speakers: (eventId: string, signal?: AbortSignal) =>
    request<Speaker[]>(path`/api/organizer/events/${eventId}/speakers`, { signal }),
  createSpeaker: (eventId: string, body: SpeakerRequest) =>
    request<Speaker>(path`/api/organizer/events/${eventId}/speakers`, { method: 'POST', body }),
  updateSpeaker: (eventId: string, speakerId: string, body: SpeakerRequest) =>
    request<Speaker>(path`/api/organizer/events/${eventId}/speakers/${speakerId}`, {
      method: 'PUT',
      body,
    }),
  deleteSpeaker: (eventId: string, speakerId: string) =>
    request<void>(path`/api/organizer/events/${eventId}/speakers/${speakerId}`, { method: 'DELETE' }),

  // sessions
  sessions: (eventId: string, signal?: AbortSignal) =>
    request<Session[]>(path`/api/organizer/events/${eventId}/sessions`, { signal }),
  createSession: (eventId: string, body: SessionRequest) =>
    request<Session>(path`/api/organizer/events/${eventId}/sessions`, { method: 'POST', body }),
  updateSession: (eventId: string, sessionId: string, body: SessionRequest) =>
    request<Session>(path`/api/organizer/events/${eventId}/sessions/${sessionId}`, {
      method: 'PUT',
      body,
    }),
  deleteSession: (eventId: string, sessionId: string) =>
    request<void>(path`/api/organizer/events/${eventId}/sessions/${sessionId}`, { method: 'DELETE' }),

  // surveys
  surveys: (eventId: string, signal?: AbortSignal) =>
    request<Survey[]>(path`/api/organizer/events/${eventId}/surveys`, { signal }),
  createSurvey: (eventId: string, body: SurveyRequest) =>
    request<Survey>(path`/api/organizer/events/${eventId}/surveys`, { method: 'POST', body }),
  surveySubmissions: (eventId: string, surveyId: string, signal?: AbortSignal) =>
    request<SurveySubmission[]>(
      path`/api/organizer/events/${eventId}/surveys/${surveyId}/responses`,
      { signal },
    ),

  // attendees / check-in / analytics
  registrations: (eventId: string, params: RegistrationListParams = {}, signal?: AbortSignal) =>
    request<Registration[]>(
      path`/api/organizer/events/${eventId}/registrations` +
        qs({
          status: params.status,
          registrationTypeId: params.registrationTypeId,
          query: params.query,
          sort: params.sort,
        }),
      { signal },
    ),
  checkIn: (eventId: string, ticketCode: string) =>
    request<CheckInResponse>(path`/api/organizer/events/${eventId}/check-in`, {
      method: 'POST',
      body: { ticketCode },
    }),
  analytics: (eventId: string, signal?: AbortSignal) =>
    request<Analytics>(path`/api/organizer/events/${eventId}/analytics`, { signal }),

  exportRegistrationsCsv: (eventId: string) =>
    request<Blob>(path`/api/organizer/events/${eventId}/registrations/export.csv`, {
      responseType: 'blob',
    }),
};
