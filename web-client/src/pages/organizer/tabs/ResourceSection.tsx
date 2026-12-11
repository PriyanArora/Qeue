import type { ReactNode } from 'react';
import { AlertCircle } from 'lucide-react';
import { Alert, AlertAction, AlertDescription, AlertTitle } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Empty, EmptyContent, EmptyDescription, EmptyHeader, EmptyTitle } from '@/components/ui/empty';
import { PageLoading } from '@/components/layout/Page';
import { errorMessage } from '@/lib/api';

/** Titled list section with loading, error and empty states for an organizer resource. */
export function ResourceSection({
  title,
  description,
  action,
  loading,
  error,
  onRetry,
  isEmpty,
  emptyTitle,
  emptyDescription,
  emptyAction,
  children,
}: {
  title: string;
  description: string;
  action?: ReactNode;
  loading: boolean;
  error: unknown;
  onRetry: () => void;
  isEmpty: boolean;
  emptyTitle: string;
  emptyDescription: string;
  emptyAction?: ReactNode;
  children: ReactNode;
}) {
  return (
    <section className="flex flex-col gap-4">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h2 className="text-base font-semibold">{title}</h2>
          <p className="text-sm text-muted-foreground">{description}</p>
        </div>
        {action}
      </div>
      {loading ? (
        <PageLoading />
      ) : error ? (
        <Alert variant="destructive">
          <AlertCircle />
          <AlertTitle>Could not load {title.toLowerCase()}</AlertTitle>
          <AlertDescription>{errorMessage(error, 'Something went wrong.')}</AlertDescription>
          <AlertAction>
            <Button variant="outline" size="xs" onClick={onRetry}>
              Retry
            </Button>
          </AlertAction>
        </Alert>
      ) : isEmpty ? (
        <Empty className="border border-dashed">
          <EmptyHeader>
            <EmptyTitle>{emptyTitle}</EmptyTitle>
            <EmptyDescription>{emptyDescription}</EmptyDescription>
          </EmptyHeader>
          {emptyAction ? <EmptyContent>{emptyAction}</EmptyContent> : null}
        </Empty>
      ) : (
        children
      )}
    </section>
  );
}
