import { QueryClient, type QueryObserverOptions } from '@tanstack/react-query';
import { ApiError } from '@/lib/api';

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
