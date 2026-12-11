import type { ReactNode } from 'react';
import { AlertCircle } from 'lucide-react';
import { Alert, AlertAction, AlertTitle } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { PageLoading } from '@/components/layout/Page';
import { errorMessage } from '@/lib/api';

interface LoadState {
  isPending: boolean;
  data: unknown;
  error: unknown;
  refetch: () => unknown;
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
    return (
      <Alert variant="destructive">
        <AlertCircle />
        <AlertTitle>{errorMessage(query.error, 'Something went wrong.')}</AlertTitle>
        <AlertAction>
          <Button variant="outline" size="xs" onClick={() => void query.refetch()}>
            Retry
          </Button>
        </AlertAction>
      </Alert>
    );
  }

  return isEmpty ? empty : children;
}
