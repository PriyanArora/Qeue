import { QueryCache, QueryClient, type QueryKey, type QueryObserverOptions } from '@tanstack/react-query';
import { toast } from 'sonner';
import { api, ApiError, errorMessage, publicApi } from '@/lib/api';

const MAX_RETRIES = 3;

/** A 4xx shows at once, every other failure retries up to three times. */
function shouldRetry(failureCount: number, error: Error): boolean {
  const clientError = error instanceof ApiError && error.status >= 400 && error.status < 500;
  return !clientError && failureCount < MAX_RETRIES;
}

/** The app's query cache, where tests pass `{ retryDelay: 0 }`. */
export function createQueryClient(queryOverrides: Pick<QueryObserverOptions, 'retryDelay'> = {}): QueryClient {
  // A failed background refetch keeps the page's data on screen and only warns.
  const queryCache = new QueryCache({
    onError: (error, query) => {
      if (query.state.data !== undefined) {
        toast.error(errorMessage(error, 'Could not refresh this page.'));
      }
    },
  });
  return new QueryClient({ queryCache, defaultOptions: { queries: { retry: shouldRetry, ...queryOverrides } } });
}

/** The keys of an event's seats and the caller's registration for it, which a register or a cancel changes. */
export function eventSeatKeys(eventId: string): QueryKey[] {
  const byEvent = { params: { path: { eventId } } };
  return [
    publicApi.queryOptions('get', '/api/events/{eventId}/availability', byEvent).queryKey,
    api.queryOptions('get', '/api/me/events/{eventId}/registration', byEvent).queryKey,
  ];
}
