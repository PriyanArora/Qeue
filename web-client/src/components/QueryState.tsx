import type { ReactNode } from 'react';
import { PageLoading } from '@/components/layout/Page';
import { LoadError } from '@/components/LoadError';
import { errorMessage } from '@/lib/api';

export interface LoadState {
  isPending: boolean;
  data: unknown;
  error: unknown;
  refetch: () => unknown;
}

/** Several loads as one: pending while any is, failed when any has no data, and Retry refetches the failed ones. */
export function allLoads(loads: LoadState[]): LoadState {
  const failed = loads.filter((load) => load.data === undefined);
  return {
    isPending: loads.some((load) => load.isPending),
    data: failed.length === 0 ? loads.map((load) => load.data) : undefined,
    error: failed.find((load) => load.error)?.error ?? null,
    refetch: () => {
      for (const load of failed) {
        void load.refetch();
      }
    },
  };
}

/** One load on screen: loading, then an error with Retry, then the empty state, then the content. */
export function QueryState({
  query,
  isEmpty = false,
  loading = <PageLoading />,
  empty = null,
  children,
}: {
  query: LoadState;
  isEmpty?: boolean;
  loading?: ReactNode;
  empty?: ReactNode;
  children: ReactNode;
}) {
  if (query.isPending) {
    return loading;
  }

  // A failed refetch keeps the data on screen, and the query cache warns once.
  if (query.data === undefined) {
    return <LoadError message={errorMessage(query.error, 'Something went wrong.')} onRetry={() => void query.refetch()} />;
  }

  return isEmpty ? empty : children;
}
