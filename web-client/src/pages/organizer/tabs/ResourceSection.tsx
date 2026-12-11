import type { ReactNode } from 'react';
import { Empty, EmptyContent, EmptyDescription, EmptyHeader, EmptyTitle } from '@/components/ui/empty';
import { QueryState } from '@/components/QueryState';

/** Titled list section with loading, error and empty states for an organizer resource, plus its dialogs, which open in every state. */
export function ResourceSection({
  title,
  description,
  action,
  query,
  isEmpty,
  emptyTitle,
  emptyDescription,
  emptyAction,
  dialogs,
  children,
}: {
  title: string;
  description: string;
  action?: ReactNode;
  query: Parameters<typeof QueryState>[0]['query'];
  isEmpty: boolean;
  emptyTitle: string;
  emptyDescription: string;
  emptyAction?: ReactNode;
  dialogs?: ReactNode;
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
      <QueryState
        query={query}
        isEmpty={isEmpty}
        empty={
          <Empty className="border border-dashed">
            <EmptyHeader>
              <EmptyTitle>{emptyTitle}</EmptyTitle>
              <EmptyDescription>{emptyDescription}</EmptyDescription>
            </EmptyHeader>
            {emptyAction ? <EmptyContent>{emptyAction}</EmptyContent> : null}
          </Empty>
        }
      >
        {children}
      </QueryState>
      {dialogs}
    </section>
  );
}
