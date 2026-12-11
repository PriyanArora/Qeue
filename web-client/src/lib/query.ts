import { QueryClient, type QueryObserverOptions } from '@tanstack/react-query';
import { api, ApiError, publicApi } from '@/lib/api';

const MAX_RETRIES = 3;

/** A 4xx shows at once, every other failure retries up to three times. */
function shouldRetry(failureCount: number, error: Error): boolean {
  const clientError = error instanceof ApiError && error.status >= 400 && error.status < 500;
  return !clientError && failureCount < MAX_RETRIES;
}

/** The app's query cache, where tests pass `{ retryDelay: 0 }`. */
export function createQueryClient(queryOverrides: Pick<QueryObserverOptions, 'retryDelay'> = {}): QueryClient {
  return new QueryClient({ defaultOptions: { queries: { retry: shouldRetry, ...queryOverrides } } });
}

/** Marks an event's seats and the caller's registration for it stale after a register or a cancel. */
export function invalidateEventSeats(queryClient: QueryClient, eventId: string): Promise<void[]> {
  const byEvent = { params: { path: { eventId } } };
  return Promise.all([
    queryClient.invalidateQueries({ queryKey: publicApi.queryOptions('get', '/api/events/{eventId}/availability', byEvent).queryKey }),
    queryClient.invalidateQueries({ queryKey: api.queryOptions('get', '/api/me/events/{eventId}/registration', byEvent).queryKey }),
  ]);
}
