import type { ReactNode } from 'react';
import { generatePath, Link, useNavigate, useParams } from 'react-router';
import { AlertCircle, ArrowRight, Building2, CheckCircle2, ClipboardList, Ticket } from 'lucide-react';
import { api, errorMessage, publicApi } from '@/lib/api';
import { useAuth } from '@/lib/auth';
import { eventFormatLabel, eventStatusMeta } from '@/lib/labels';
import { formatDate, formatDateTime, formatTime } from '@/lib/datetime';
import { eventPermissions } from '@/lib/eventPermissions';
import { Container, PageLoading } from '@/components/layout/Page';
import { EventBanner } from '@/components/events/EventBanner';
import { SpeakerCard } from '@/pages/events/SpeakerCard';
import { AgendaList } from '@/pages/events/AgendaList';
import { Alert, AlertAction, AlertTitle } from '@/components/ui/alert';
import { AspectRatio } from '@/components/ui/aspect-ratio';
import { Badge } from '@/components/ui/badge';
import { Button, buttonVariants } from '@/components/ui/button';
import { Card, CardContent, CardFooter, CardHeader, CardTitle } from '@/components/ui/card';
import { Empty, EmptyDescription, EmptyHeader, EmptyMedia, EmptyTitle } from '@/components/ui/empty';
import { Item, ItemContent, ItemDescription, ItemGroup, ItemTitle } from '@/components/ui/item';
import { Separator } from '@/components/ui/separator';
import { PATHS } from '@/paths';

export function EventDetailPage() {
  const { eventId = '' } = useParams();
  const byEvent = { params: { path: { eventId } } };
  const { data: event, isPending, error, refetch } = publicApi.useQuery('get', '/api/events/{eventId}', byEvent);
  const { data: speakers } = publicApi.useQuery('get', '/api/events/{eventId}/speakers', byEvent);
  const { data: sessions } = publicApi.useQuery('get', '/api/events/{eventId}/sessions', byEvent);
  const { data: types } = publicApi.useQuery('get', '/api/events/{eventId}/registration-types', byEvent);
  const { data: availability } = publicApi.useQuery('get', '/api/events/{eventId}/availability', byEvent);

  if (isPending) {
    return <PageLoading label="Loading event…" />;
  }

  if (error || !event) {
    return (
      <Container>
        <Alert variant="destructive">
          <AlertCircle />
          <AlertTitle>{errorMessage(error, 'Event not found.')}</AlertTitle>
          <AlertAction>
            <Button variant="outline" size="xs" onClick={() => void refetch()}>
              Retry
            </Button>
          </AlertAction>
        </Alert>
      </Container>
    );
  }

  const { cancelled, registrationOpen } = eventPermissions(event);
  const registrationClosed = !registrationOpen;
  // Seats come from the server, and an unread figure never shows sold out
  const soldOut = availability?.availableSeats === 0;
  const seatsByType = new Map(availability?.registrationTypes.map((t) => [t.registrationTypeId, t.availableSeats]));
  const activeTypes = (types ?? []).filter((t) => t.active).sort((a, b) => a.sortOrder - b.sortOrder);
  const publishedSpeakers = speakers ?? [];
  const publishedSessions = sessions ?? [];

  return (
    <Container>
      <title>{`${event.title} | qeue`}</title>
      <AspectRatio ratio={21 / 8} className="overflow-hidden rounded-xl">
        <EventBanner event={event} />
      </AspectRatio>
      <div className="mt-6 flex flex-wrap items-center gap-2">
        <Badge variant="secondary">{event.category}</Badge>
        <Badge variant="outline">{eventFormatLabel[event.eventFormat]}</Badge>
        {cancelled ? (
          <Badge variant={eventStatusMeta[event.status].variant}>{eventStatusMeta[event.status].label}</Badge>
        ) : null}
      </div>
      <h1 className="mt-3 max-w-3xl text-3xl font-semibold tracking-tight sm:text-4xl">{event.title}</h1>

      {cancelled ? (
        <Alert variant="destructive" className="mt-6">
          <AlertCircle />
          <AlertTitle>This event has been cancelled by the organizer.</AlertTitle>
        </Alert>
      ) : null}

      <div className="mt-8 grid gap-8 lg:grid-cols-[1fr_360px]">
        <div className="flex flex-col gap-10">
          <section>
            <h2 className="text-lg font-semibold">About this event</h2>
            <p className="mt-3 whitespace-pre-wrap text-sm leading-relaxed text-muted-foreground">{event.description}</p>
          </section>

          {publishedSessions.length > 0 ? (
            <section>
              <h2 className="mb-4 text-lg font-semibold">Sessions</h2>
              <AgendaList sessions={publishedSessions} timezone={event.timezone} />
            </section>
          ) : null}

          {publishedSpeakers.length > 0 ? (
            <section>
              <h2 className="mb-4 text-lg font-semibold">Speakers</h2>
              <div className="grid gap-4 sm:grid-cols-2">
                {publishedSpeakers.map((sp) => (
                  <SpeakerCard key={sp.id} speaker={sp} />
                ))}
              </div>
            </section>
          ) : null}

          {publishedSessions.length === 0 && publishedSpeakers.length === 0 ? (
            <Empty className="border">
              <EmptyHeader>
                <EmptyMedia variant="icon">
                  <ClipboardList />
                </EmptyMedia>
                <EmptyTitle>Agenda coming soon</EmptyTitle>
                <EmptyDescription>The organizer hasn't published sessions or speakers for this event yet.</EmptyDescription>
              </EmptyHeader>
            </Empty>
          ) : null}
        </div>

        <div className="lg:sticky lg:top-24 lg:self-start">
          <Card>
            <CardHeader>
              <CardTitle>Event details</CardTitle>
            </CardHeader>
            <CardContent>
              <dl className="flex flex-col gap-3">
                <MetaRow label="Date">{formatDate(event.startsAt, event.timezone)}</MetaRow>
                <MetaRow label="Time">
                  {formatTime(event.startsAt, event.timezone)} – {formatTime(event.endsAt, event.timezone)}
                  <span className="block font-mono text-xs text-muted-foreground">{event.timezone}</span>
                </MetaRow>
                {event.eventFormat === 'ONLINE' ? (
                  <MetaRow label="Location">Online event</MetaRow>
                ) : (
                  <MetaRow label="Venue">
                    {event.venueName}
                    <span className="block text-xs text-muted-foreground">
                      {event.venueAddress}, {event.venueCity}
                    </span>
                  </MetaRow>
                )}
                <MetaRow label="Capacity">{event.capacity} attendees</MetaRow>
              </dl>
            </CardContent>
            {activeTypes.length > 0 ? (
              <>
                <Separator />
                <CardContent>
                  <h3 className="mb-2 text-sm font-medium">Registration types</h3>
                  <ItemGroup className="gap-2">
                    {activeTypes.map((t) => (
                      <Item key={t.id} variant="outline" size="sm">
                        <ItemContent>
                          <ItemTitle>{t.name}</ItemTitle>
                          {t.description ? <ItemDescription>{t.description}</ItemDescription> : null}
                        </ItemContent>
                        {seatsByType.get(t.id) === 0 ? (
                          <Badge variant="secondary">Sold out</Badge>
                        ) : (
                          <Badge variant="outline">{t.capacity} seats</Badge>
                        )}
                      </Item>
                    ))}
                  </ItemGroup>
                </CardContent>
              </>
            ) : null}
            <CardFooter className="flex-col items-stretch gap-2">
              <RegisterAction eventId={eventId} registrationClosed={registrationClosed} soldOut={soldOut} />
            </CardFooter>
          </Card>

          <div className="mt-4 flex flex-col items-center gap-2">
            <Link to={generatePath(PATHS.eventSurvey, { eventId })} className={buttonVariants({ variant: 'ghost', size: 'sm' })}>
              Took part already? Leave feedback
            </Link>
            <p className="font-mono text-xs text-muted-foreground">Updated {formatDateTime(event.updatedAt)}</p>
          </div>
        </div>
      </div>
    </Container>
  );
}

interface RegisterActionProps {
  eventId: string;
  registrationClosed: boolean;
  soldOut: boolean;
}

/** The footer action: the first of already registered, closed, sold out, then sign in, register or the organizer note. */
function RegisterAction({ eventId, registrationClosed, soldOut }: RegisterActionProps) {
  const { isAuthenticated, isAttendee } = useAuth();
  const navigate = useNavigate();
  const byEvent = { params: { path: { eventId } } };
  const { data: mine } = api.useQuery('get', '/api/me/events/{eventId}/registration', byEvent, { enabled: isAttendee });
  const alreadyRegistered = Boolean(mine?.registrationId);
  const registerPath = generatePath(PATHS.eventRegister, { eventId });

  const onRegister = () => {
    if (isAuthenticated) {
      void navigate(registerPath);
    } else {
      void navigate(PATHS.login, { state: { from: registerPath } });
    }
  };

  if (alreadyRegistered) {
    return (
      <>
        <Button disabled size="lg">
          <CheckCircle2 data-icon="inline-start" />
          Already registered
        </Button>
        <Link to={PATHS.myRegistrations} className={buttonVariants({ variant: 'outline' })}>
          View your ticket
        </Link>
      </>
    );
  }

  if (registrationClosed || soldOut) {
    return (
      <Button disabled size="lg">
        {registrationClosed ? 'Registration closed' : 'Sold out'}
      </Button>
    );
  }

  if (!isAuthenticated) {
    return (
      <>
        <Button size="lg" onClick={onRegister}>
          Sign in to register
          <ArrowRight data-icon="inline-end" />
        </Button>
        <p className="text-center text-xs text-muted-foreground">
          New here?{' '}
          <Link to={PATHS.signup} className="underline underline-offset-4 hover:text-foreground">
            Create an account
          </Link>
        </p>
      </>
    );
  }

  if (!isAttendee) {
    return (
      <Alert>
        <Building2 />
        <AlertTitle>You're signed in as an organizer. Switch to an attendee account to register.</AlertTitle>
      </Alert>
    );
  }

  return (
    <Button size="lg" onClick={onRegister}>
      <Ticket data-icon="inline-start" />
      Register for this event
    </Button>
  );
}

function MetaRow({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div className="flex items-start justify-between gap-4">
      <dt className="shrink-0 text-muted-foreground">{label}</dt>
      <dd className="text-right">{children}</dd>
    </div>
  );
}
