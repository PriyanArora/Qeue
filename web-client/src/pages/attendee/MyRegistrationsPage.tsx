import { useMemo, useState } from 'react';
import { Link } from 'react-router-dom';
import { toast } from 'sonner';
import {
  AlertCircleIcon,
  BanIcon,
  CalendarSearchIcon,
  MessageSquareTextIcon,
  TicketIcon,
} from 'lucide-react';
import { registrationsApi, errorMessage } from '../../lib/api';
import { useApi } from '../../hooks/useApi';
import type { Registration } from '../../lib/types';
import {
  checkInMeta,
  formatDate,
  formatTime,
  isPast,
  registrationStatusMeta,
} from '../../lib/format';
import { Container, PageHeader, PageLoading } from '@/components/layout/Page';
import { Alert, AlertAction, AlertTitle } from '@/components/ui/alert';
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from '@/components/ui/alert-dialog';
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
import { TicketModal } from '../../components/events/TicketModal';

export function MyRegistrationsPage() {
  const { data, initialLoading, error, reload, setData } = useApi((s) => registrationsApi.mine(s), []);
  const [ticketFor, setTicketFor] = useState<Registration | null>(null);
  const [cancelFor, setCancelFor] = useState<Registration | null>(null);

  const { upcoming, past } = useMemo(() => {
    const list = (data ?? []).slice().sort((a, b) => +new Date(b.startsAt) - +new Date(a.startsAt));
    return {
      upcoming: list.filter((r) => !isPast(r.startsAt)).reverse(),
      past: list.filter((r) => isPast(r.startsAt)),
    };
  }, [data]);

  const doCancel = async () => {
    if (!cancelFor) return;
    const target = cancelFor;
    setCancelFor(null);
    try {
      const updated = await registrationsApi.cancel(target.registrationId);
      setData((prev) =>
        (prev ?? []).map((r) => (r.registrationId === updated.registrationId ? updated : r)),
      );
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
          <Link to="/events" className={buttonVariants({ variant: 'outline' })}>
            <CalendarSearchIcon />
            Find events
          </Link>
        }
      />

      {initialLoading ? (
        <PageLoading />
      ) : error ? (
        <Alert variant="destructive">
          <AlertCircleIcon />
          <AlertTitle>{error}</AlertTitle>
          <AlertAction>
            <Button size="sm" variant="outline" onClick={reload}>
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
            <Link to="/events" className={buttonVariants({ size: 'sm' })}>
              Browse events
            </Link>
          </EmptyContent>
        </Empty>
      ) : (
        <div className="space-y-10">
          <RegSection title="Upcoming" regs={upcoming} onTicket={setTicketFor} onCancel={setCancelFor} />
          <RegSection title="Past" regs={past} onTicket={setTicketFor} onCancel={setCancelFor} past />
        </div>
      )}

      <TicketModal registration={ticketFor} open={!!ticketFor} onClose={() => setTicketFor(null)} />

      <AlertDialog open={!!cancelFor} onOpenChange={(next) => !next && setCancelFor(null)}>
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>Cancel registration?</AlertDialogTitle>
            <AlertDialogDescription>
              This frees up your seat for {cancelFor?.eventTitle}. You can register again later if
              seats remain.
            </AlertDialogDescription>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel>Keep registration</AlertDialogCancel>
            <AlertDialogAction variant="destructive" onClick={doCancel}>
              Cancel registration
            </AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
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
  if (regs.length === 0) return null;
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
                  <Link to={`/events/${r.eventId}`} className="text-base hover:underline">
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
                    <TicketIcon />
                    Ticket
                  </Button>
                ) : null}
                {past ? (
                  <Link to={`/events/${r.eventId}/survey`} className={buttonVariants({ variant: 'outline', size: 'sm' })}>
                    <MessageSquareTextIcon />
                    Survey
                  </Link>
                ) : !cancelled ? (
                  <Button size="sm" variant="destructive" onClick={() => onCancel(r)}>
                    <BanIcon />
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
