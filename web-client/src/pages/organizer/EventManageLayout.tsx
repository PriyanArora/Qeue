import { Suspense, useEffect, useState } from 'react';
import { Link, NavLink, Outlet, useMatch, useParams } from 'react-router';
import { toast } from 'sonner';
import {
  AlertCircle,
  BarChart3,
  Ban,
  CalendarRange,
  ClipboardList,
  ExternalLink,
  LayoutDashboard,
  MessageSquareText,
  ScanLine,
  Send,
  Settings2,
  Users,
} from 'lucide-react';
import { Alert, AlertAction, AlertDescription, AlertTitle } from '@/components/ui/alert';
import { Badge } from '@/components/ui/badge';
import { Button, buttonVariants } from '@/components/ui/button';
import { Tabs, TabsList, TabsTrigger } from '@/components/ui/tabs';
import { organizerApi, errorMessage } from '@/lib/api';
import { useApi } from '@/hooks/useApi';
import { eventFormatLabel, eventStatusMeta } from '@/lib/labels';
import { formatDate, formatTime } from '@/lib/datetime';
import { Container, Breadcrumbs, PageLoading } from '@/components/layout/Page';
import { ConfirmDialog } from '@/components/ConfirmDialog';

const TABS = [
  { to: '.', label: 'Overview', icon: LayoutDashboard },
  { to: 'details', label: 'Details', icon: Settings2 },
  { to: 'registration', label: 'Registration', icon: ClipboardList },
  { to: 'agenda', label: 'Agenda', icon: CalendarRange },
  { to: 'attendees', label: 'Attendees', icon: Users },
  { to: 'check-in', label: 'Check-in', icon: ScanLine },
  { to: 'analytics', label: 'Analytics', icon: BarChart3 },
  { to: 'surveys', label: 'Surveys', icon: MessageSquareText },
];

export function EventManageLayout() {
  const { eventId = '' } = useParams();
  const activeTab = useMatch('/organizer/events/:eventId/:tab')?.params.tab ?? '.';
  const { data: event, initialLoading, error, reload } = useApi(
    (s) => organizerApi.getEvent(eventId, s),
    [eventId],
  );
  const [publishOpen, setPublishOpen] = useState(false);
  const [cancelOpen, setCancelOpen] = useState(false);

  // A failed background refetch keeps the page on screen and only warns.
  const loaded = event !== null;
  useEffect(() => {
    if (error && loaded) {
      toast.error(error);
    }
  }, [error, loaded]);

  if (initialLoading) {
    return <PageLoading label="Loading event…" />;
  }

  if (!event) {
    return (
          <Container>
            <Alert variant="destructive">
              <AlertCircle />
              <AlertTitle>Could not load this event</AlertTitle>
              <AlertDescription>{error ?? 'Event not found.'}</AlertDescription>
              <AlertAction>
                <Button variant="outline" size="xs" onClick={reload}>
                  Retry
                </Button>
              </AlertAction>
            </Alert>
          </Container>
        );
  }

  const publish = async () => {
    try {
      await organizerApi.publish(eventId);
      toast.success('Event published. It’s now public.');
      reload();
    } catch (err) {
      toast.error(errorMessage(err, 'Could not publish.'));
    }
  };

  const cancelEvent = async () => {
    try {
      await organizerApi.cancel(eventId);
      toast.success('Event cancelled.');
      reload();
    } catch (err) {
      toast.error(errorMessage(err, 'Could not cancel.'));
    }
  };

  const status = eventStatusMeta[event.status];

  return (
    <>
      <title>{`${event.title} | qeue`}</title>
      <div className="border-b bg-card">
        <Container className="flex flex-col gap-4 pb-0">
          <Breadcrumbs items={[{ label: 'Organizer', to: '/organizer' }, { label: event.title }]} />
          <div className="flex flex-wrap items-start justify-between gap-4">
            <div className="flex flex-col gap-2">
              <div className="flex flex-wrap items-center gap-2">
                <Badge variant={status.variant}>{status.label}</Badge>
                <span className="text-xs text-muted-foreground">
                  {eventFormatLabel[event.eventFormat]} · {event.category}
                </span>
              </div>
              <h1 className="text-2xl font-semibold tracking-tight">{event.title}</h1>
              <p className="font-mono text-xs text-muted-foreground">
                {formatDate(event.startsAt, event.timezone)} · {formatTime(event.startsAt, event.timezone)}–
                {formatTime(event.endsAt, event.timezone)} · {event.timezone}
              </p>
            </div>
            <div className="flex flex-wrap items-center gap-2">
              {event.status === 'PUBLISHED' ? (
                <Link to={`/events/${event.id}`} className={buttonVariants({ variant: 'outline' })}>
                  View public page
                  <ExternalLink />
                </Link>
              ) : null}
              {event.status === 'DRAFT' ? (
                <Button onClick={() => setPublishOpen(true)}>
                  <Send data-icon="inline-start" />
                  Publish
                </Button>
              ) : null}
              {event.status !== 'CANCELLED' ? (
                <Button variant="destructive" onClick={() => setCancelOpen(true)}>
                  <Ban data-icon="inline-start" />
                  Cancel event
                </Button>
              ) : null}
            </div>
          </div>

          <Tabs value={activeTab} className="overflow-x-auto">
            <TabsList variant="line">
              {TABS.map((t) => (
                <TabsTrigger
                  key={t.to}
                  value={t.to}
                  nativeButton={false}
                  render={<NavLink to={t.to} end={t.to === '.'} />}
                >
                  <t.icon />
                  {t.label}
                </TabsTrigger>
              ))}
            </TabsList>
          </Tabs>
        </Container>
      </div>

      <Container>
        <Suspense fallback={<PageLoading />}>
          <Outlet context={{ event, reload }} />
        </Suspense>
      </Container>

      <ConfirmDialog
        open={publishOpen}
        onClose={() => setPublishOpen(false)}
        onConfirm={publish}
        title="Publish this event?"
        message="Publishing makes the event public and opens registration. You can still edit details afterward."
        confirmLabel="Publish event"
      />
      <ConfirmDialog
        open={cancelOpen}
        onClose={() => setCancelOpen(false)}
        onConfirm={cancelEvent}
        title="Cancel this event?"
        message="Cancelling closes registration and marks the event as cancelled for everyone. This cannot be undone."
        confirmLabel="Cancel event"
        destructive
      />
    </>
  );
}
