import { useMemo, useState } from 'react';
import { type InfiniteData, useQueryClient } from '@tanstack/react-query';
import { generatePath, Link } from 'react-router';
import { toast } from 'sonner';
import {
  AlertCircleIcon,
  BanIcon,
  CalendarSearchIcon,
  MessageSquareTextIcon,
  TicketIcon,
} from 'lucide-react';
import { api, errorMessage, PAGED_LIST } from '@/lib/api';
import type { Registration, RegistrationPage } from '@/lib/types';
import { checkInMeta, registrationStatusMeta } from '@/lib/labels';
import { formatDate, formatTime, hasStarted } from '@/lib/datetime';
import { invalidateEventSeats } from '@/lib/query';
import { Container, PageHeader, PageLoading } from '@/components/layout/Page';
import { Alert, AlertAction, AlertTitle } from '@/components/ui/alert';
import { Badge } from '@/components/ui/badge';
import { Button, buttonVariants } from '@/components/ui/button';
import {
  Empty,
  EmptyContent,
  EmptyDescription,
  EmptyHeader,
  EmptyMedia,
  EmptyTitle,
} from '@/components/ui/empty';
import {
  Item,
  ItemActions,
  ItemContent,
  ItemDescription,
  ItemGroup,
  ItemTitle,
} from '@/components/ui/item';
import { ConfirmDialog } from '@/components/ConfirmDialog';
import { LoadMoreButton } from '@/components/LoadMoreButton';
import { TicketModal } from '@/pages/attendee/TicketModal';
import { PATHS } from '@/paths';

// Prefix of every cached page of the caller's registrations
const MINE_KEY = api.queryOptions('get', '/api/me/registrations').queryKey;

export function MyRegistrationsPage() {
  const queryClient = useQueryClient();
  const mineQuery = api.useInfiniteQuery('get', '/api/me/registrations', {}, PAGED_LIST);
  const { isPending, error, refetch } = mineQuery;
  const data = useMemo(() => mineQuery.data?.pages.flatMap((page) => page.content), [mineQuery.data]);
  // The cancel reply is the updated registration, so it replaces its row without a refetch.
  const cancel = api.useMutation('post', '/api/registrations/{registrationId}/cancel', {
    onSuccess: (updated) => {
      const replace = (page: RegistrationPage) => ({
        ...page,
        content: page.content.map((r) => (r.registrationId === updated.registrationId ? updated : r)),
      });
      queryClient.setQueriesData<InfiniteData<RegistrationPage>>({ queryKey: MINE_KEY }, (prev) =>
        prev && { ...prev, pages: prev.pages.map(replace) },
      );
      return invalidateEventSeats(queryClient, updated.eventId);
    },
  });
  const [ticketFor, setTicketFor] = useState<Registration | null>(null);
  const [cancelFor, setCancelFor] = useState<Registration | null>(null);

  const { upcoming, past } = useMemo(() => {
    const list = (data ?? []).slice().sort((a, b) => +new Date(b.startsAt) - +new Date(a.startsAt));
    return {
      upcoming: list.filter((r) => !hasStarted(r.startsAt)).reverse(),
      past: list.filter((r) => hasStarted(r.startsAt)),
    };
  }, [data]);

  const doCancel = async () => {
    if (!cancelFor) {
      return;
    }

    const target = cancelFor;

    try {
      await cancel.mutateAsync({ params: { path: { registrationId: target.registrationId } } });
      toast.success('Registration cancelled.');
    } catch (err) {
      toast.error(errorMessage(err, 'Could not cancel.'));
    }
  };

  return (
    <Container>
      <title>My tickets | qeue</title>
      <PageHeader
        title="My tickets"
        description="Your event registrations, tickets, and feedback in one place."
        actions={
          <Link to={PATHS.events} className={buttonVariants({ variant: 'outline' })}>
            <CalendarSearchIcon />
            Find events
          </Link>
        }
      />

      {isPending ? (
        <PageLoading />
      ) : error ? (
        <Alert variant="destructive">
          <AlertCircleIcon />
          <AlertTitle>{errorMessage(error, 'Something went wrong.')}</AlertTitle>
          <AlertAction>
            <Button size="sm" variant="outline" onClick={() => void refetch()}>
              Retry
            </Button>
          </AlertAction>
        </Alert>
      ) : (data ?? []).length === 0 ? (
        <Empty className="border">
          <EmptyHeader>
            <EmptyMedia variant="icon">
              <TicketIcon />
            </EmptyMedia>
            <EmptyTitle>No registrations yet</EmptyTitle>
            <EmptyDescription>
              When you register for an event, your tickets will show up here.
            </EmptyDescription>
          </EmptyHeader>
          <EmptyContent>
            <Link to={PATHS.events} className={buttonVariants({ size: 'sm' })}>
              Browse events
            </Link>
          </EmptyContent>
        </Empty>
      ) : (
        <div className="flex flex-col gap-10">
          <RegSection title="Upcoming" regs={upcoming} onTicket={setTicketFor} onCancel={setCancelFor} />
          <RegSection title="Past" regs={past} onTicket={setTicketFor} onCancel={setCancelFor} past />
          <LoadMoreButton query={mineQuery} />
        </div>
      )}

      <TicketModal registration={ticketFor} open={!!ticketFor} onClose={() => setTicketFor(null)} />

      <ConfirmDialog
        open={!!cancelFor}
        onClose={() => setCancelFor(null)}
        onConfirm={doCancel}
        title="Cancel registration?"
        message={`This frees up your seat for ${cancelFor?.eventTitle}. You can register again later if seats remain.`}
        confirmLabel="Cancel registration"
        destructive
      />
    </Container>
  );
}

function RegSection({
  title,
  regs,
  onTicket,
  onCancel,
  past = false,
}: {
  title: string;
  regs: Registration[];
  onTicket: (r: Registration) => void;
  onCancel: (r: Registration) => void;
  past?: boolean;
}) {
  if (regs.length === 0) {
    return null;
  }

  return (
    <section>
      <h2 className="mb-4 flex items-center gap-2 text-sm font-medium text-muted-foreground">
        {title}
        <Badge variant="outline">{regs.length}</Badge>
      </h2>
      <ItemGroup>
        {regs.map((r) => {
          const cancelled = r.status === 'CANCELLED';
          const status = registrationStatusMeta[r.status];
          const checkIn = checkInMeta[r.checkInStatus];
          return (
            <Item key={r.registrationId} variant="outline">
              <ItemContent>
                <div className="flex flex-wrap items-center gap-2">
                  <Badge variant={status.variant}>{status.label}</Badge>
                  <Badge variant={checkIn.variant}>{checkIn.label}</Badge>
                  {r.registrationTypeNameSnapshot ? (
                    <Badge variant="secondary">{r.registrationTypeNameSnapshot}</Badge>
                  ) : null}
                </div>
                <ItemTitle>
                  <Link to={generatePath(PATHS.event, { eventId: r.eventId })} className="text-base hover:underline">
                    {r.eventTitle}
                  </Link>
                </ItemTitle>
                <ItemDescription className="font-mono text-xs">
                  {formatDate(r.startsAt)} · {formatTime(r.startsAt)}
                </ItemDescription>
              </ItemContent>
              <ItemActions>
                {!cancelled ? (
                  <Button size="sm" onClick={() => onTicket(r)}>
                    <TicketIcon data-icon="inline-start" />
                    Ticket
                  </Button>
                ) : null}
                {past && !cancelled ? (
                  <Link to={generatePath(PATHS.eventSurvey, { eventId: r.eventId })} className={buttonVariants({ variant: 'outline', size: 'sm' })}>
                    <MessageSquareTextIcon />
                    Survey
                  </Link>
                ) : !past && !cancelled ? (
                  <Button size="sm" variant="destructive" onClick={() => onCancel(r)}>
                    <BanIcon data-icon="inline-start" />
                    Cancel
                  </Button>
                ) : null}
              </ItemActions>
            </Item>
          );
        })}
      </ItemGroup>
    </section>
  );
}
