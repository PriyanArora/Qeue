import { useEffect, useState } from 'react';
import { generatePath, Link, NavLink, Outlet, useMatch, useParams } from 'react-router';
import { toast } from 'sonner';
import { AlertCircle, Ban, ExternalLink, Send } from 'lucide-react';
import { Alert, AlertAction, AlertDescription, AlertTitle } from '@/components/ui/alert';
import { Badge } from '@/components/ui/badge';
import { Button, buttonVariants } from '@/components/ui/button';
import { Tabs, TabsList, TabsTrigger } from '@/components/ui/tabs';
import { useQuery } from '@tanstack/react-query';
import { client, errorMessage } from '@/lib/api';
import { eventQueries, organizerEvents } from '@/pages/organizer/eventQueries';
import { useSave } from '@/pages/organizer/tabs/useSave';
import { eventFormatLabel, eventStatusMeta } from '@/lib/labels';
import { formatDate, formatTime } from '@/lib/datetime';
import { eventPermissions } from '@/lib/eventPermissions';
import { Container, Breadcrumbs, PageLoading } from '@/components/layout/Page';
import { ConfirmDialog } from '@/components/ConfirmDialog';
import { EVENT_TABS, PATHS } from '@/paths';

const TABS = Object.values(EVENT_TABS);
const TAB_PATTERN = `${PATHS.organizerEvent}/:tab`;

export function EventManageLayout() {
  const { eventId = '' } = useParams();
  const activeTab = useMatch(TAB_PATTERN)?.params.tab ?? '.';
  const eventQuery = eventQueries(eventId).event;
  const { data: event, isPending, error, refetch } = useQuery(eventQuery);
  const byEvent = { params: { path: { eventId } } };
  const changes = [eventQuery.queryKey, organizerEvents.queryKey];
  const publish = useSave(
    () => client.POST('/api/organizer/events/{eventId}/publish', byEvent),
    changes,
    'Event published. It’s now public.',
    'Could not publish.',
  );
  const cancel = useSave(
    () => client.POST('/api/organizer/events/{eventId}/cancel', byEvent),
    changes,
    'Event cancelled.',
    'Could not cancel.',
  );
  const [publishOpen, setPublishOpen] = useState(false);
  const [cancelOpen, setCancelOpen] = useState(false);

  // A failed background refetch keeps the page on screen and only warns.
  const loaded = event !== undefined;
  useEffect(() => {
    if (error && loaded) {
      toast.error(errorMessage(error, 'Could not refresh this event.'));
    }
  }, [error, loaded]);

  if (isPending) {
    return <PageLoading label="Loading event…" />;
  }

  if (!event) {
    return (
      <Container>
        <Alert variant="destructive">
          <AlertCircle />
          <AlertTitle>Could not load this event</AlertTitle>
          <AlertDescription>{errorMessage(error, 'Event not found.')}</AlertDescription>
          <AlertAction>
            <Button variant="outline" size="xs" onClick={() => void refetch()}>
              Retry
            </Button>
          </AlertAction>
        </Alert>
      </Container>
    );
  }

  const status = eventStatusMeta[event.status];
  const permissions = eventPermissions(event);
  const startPassedBeforePublish = permissions.canEditDetailsAndSetup && !permissions.canPublish;

  return (
    <>
      <title>{`${event.title} | qeue`}</title>
      <div className="border-b bg-card">
        <Container className="flex flex-col gap-4 pb-0">
          <Breadcrumbs items={[{ label: 'Organizer', to: PATHS.organizer }, { label: event.title }]} />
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
              {permissions.canViewPublicPage ? (
                <Link to={generatePath(PATHS.event, { eventId: event.id })} className={buttonVariants({ variant: 'outline' })}>
                  View public page
                  <ExternalLink />
                </Link>
              ) : null}
              {startPassedBeforePublish ? (
                <p className="text-sm text-muted-foreground">The start time has passed. Change the dates to publish.</p>
              ) : null}
              {permissions.canPublish ? (
                <Button onClick={() => setPublishOpen(true)}>
                  <Send data-icon="inline-start" />
                  Publish
                </Button>
              ) : null}
              {permissions.canCancel ? (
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
        <Outlet context={{ event }} />
      </Container>

      <ConfirmDialog
        open={publishOpen}
        onClose={() => setPublishOpen(false)}
        onConfirm={async () => {
          await publish.run();
        }}
        title="Publish this event?"
        message="Publishing makes the event public and opens registration. Details, registration types and questions lock once it is published."
        confirmLabel="Publish event"
      />
      <ConfirmDialog
        open={cancelOpen}
        onClose={() => setCancelOpen(false)}
        onConfirm={async () => {
          await cancel.run();
        }}
        title="Cancel this event?"
        message="Cancelling closes registration and marks the event as cancelled for everyone. This cannot be undone."
        confirmLabel="Cancel event"
        destructive
      />
    </>
  );
}
