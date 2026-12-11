import { Link } from 'react-router';
import {
  AlertCircle,
  ArrowRight,
  BarChart3,
  Bell,
  CalendarPlus,
  ClipboardList,
  MessageSquareText,
  Mic,
  ScanLine,
  Ticket,
} from 'lucide-react';
import { errorMessage, publicApi } from '@/lib/api';
import { Container } from '@/components/layout/Page';
import { EventCard, EventCardSkeleton } from '@/components/events/EventCard';
import { Alert, AlertAction, AlertTitle } from '@/components/ui/alert';
import { Button, buttonVariants } from '@/components/ui/button';
import { Card, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { Carousel, CarouselContent, CarouselItem, CarouselNext, CarouselPrevious } from '@/components/ui/carousel';
import { Empty, EmptyContent, EmptyDescription, EmptyHeader, EmptyTitle } from '@/components/ui/empty';
import { PATHS } from '@/paths';

const FEATURES = [
  { icon: CalendarPlus, title: 'Event builder', desc: 'Format, category, banner, venue, timezone, schedule and capacity, with a draft, publish and cancel lifecycle.' },
  { icon: ClipboardList, title: 'Registration forms', desc: 'Custom questions and registration types with per-type capacity enforcement.' },
  { icon: Ticket, title: 'Tickets', desc: 'Every confirmed attendee gets a ticket with a securely hashed code.' },
  { icon: ScanLine, title: 'Check-in', desc: 'Key in ticket codes at the door and track who actually showed up.' },
  { icon: BarChart3, title: 'Analytics', desc: 'Capacity, confirmations, cancellations, check-ins, no-shows and type breakdowns.' },
  { icon: MessageSquareText, title: 'Surveys', desc: 'Publish post-event surveys and collect attendee submissions.' },
  { icon: Mic, title: 'Speakers and agenda', desc: 'Add speakers and build a multi-session agenda mapped to rooms.' },
  { icon: Bell, title: 'Notifications', desc: 'Templated emails fire on registration and check-in events.' },
];

// The landing page shows the six soonest events
const UPCOMING = { params: { query: { size: 6 } } };

export function LandingPage() {
  const { data: events, isPending, error, refetch } = publicApi.useQuery('get', '/api/events', UPCOMING);
  const upcoming = (events?.content ?? [])
    .slice()
    .sort((a, b) => +new Date(a.startsAt) - +new Date(b.startsAt))
    .slice(0, 6);

  return (
    <>
      <section className="border-b">
        <Container className="py-20 text-center sm:py-28">
          <h1 className="mx-auto max-w-3xl text-4xl font-semibold tracking-tight sm:text-5xl">
            Build, publish and run events in one place
          </h1>
          <p className="mx-auto mt-4 max-w-xl text-base text-muted-foreground sm:text-lg">
            Registration, tickets, check-in, analytics and surveys, from the first draft to the last
            response.
          </p>
          <div className="mt-8 flex flex-wrap justify-center gap-3">
            <Link to={PATHS.signup} className={buttonVariants({ size: 'lg' })}>
              Get started
              <ArrowRight />
            </Link>
            <Link to={PATHS.events} className={buttonVariants({ variant: 'outline', size: 'lg' })}>
              Browse events
            </Link>
          </div>
        </Container>
      </section>

      <section>
        <Container>
          <div className="mb-6 flex items-end justify-between gap-4">
            <h2 className="text-2xl font-semibold tracking-tight">Upcoming events</h2>
            <Link to={PATHS.events} className={buttonVariants({ variant: 'link' })}>
              View all
              <ArrowRight />
            </Link>
          </div>
          {isPending ? (
            <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
              {Array.from({ length: 3 }, (_, i) => (
                <EventCardSkeleton key={i} />
              ))}
            </div>
          ) : error ? (
            <Alert variant="destructive">
              <AlertCircle />
              <AlertTitle>{errorMessage(error, 'Something went wrong.')}</AlertTitle>
              <AlertAction>
                <Button variant="outline" size="xs" onClick={() => void refetch()}>
                  Retry
                </Button>
              </AlertAction>
            </Alert>
          ) : upcoming.length === 0 ? (
            <Empty className="border">
              <EmptyHeader>
                <EmptyTitle>No published events yet</EmptyTitle>
                <EmptyDescription>Once organizers publish events, they appear here for everyone to browse.</EmptyDescription>
              </EmptyHeader>
              <EmptyContent>
                <Link to={PATHS.signup} className={buttonVariants({ size: 'sm' })}>
                  Become an organizer
                </Link>
              </EmptyContent>
            </Empty>
          ) : (
            <Carousel opts={{ align: 'start' }} className="mx-12">
              <CarouselContent>
                {upcoming.map((e) => (
                  <CarouselItem key={e.id} className="sm:basis-1/2 lg:basis-1/3">
                    <EventCard event={e} />
                  </CarouselItem>
                ))}
              </CarouselContent>
              <CarouselPrevious />
              <CarouselNext />
            </Carousel>
          )}
        </Container>
      </section>

      <section className="border-t">
        <Container>
          <h2 className="text-2xl font-semibold tracking-tight">Everything you need to run an event</h2>
          <p className="mt-2 max-w-2xl text-sm text-muted-foreground">
            From the first draft to the post-event survey, qeue covers the whole lifecycle.
          </p>
          <div className="mt-8 grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
            {FEATURES.map(({ icon: Icon, title, desc }) => (
              <Card key={title}>
                <CardHeader>
                  <Icon className="mb-2 size-5 text-muted-foreground" />
                  <CardTitle>{title}</CardTitle>
                  <CardDescription>{desc}</CardDescription>
                </CardHeader>
              </Card>
            ))}
          </div>
        </Container>
      </section>
    </>
  );
}
