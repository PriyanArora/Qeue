import { generatePath, Link } from 'react-router';
import { CalendarPlus, MapPin } from 'lucide-react';
import { Badge } from '@/components/ui/badge';
import { buttonVariants } from '@/components/ui/button';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import { Empty, EmptyContent, EmptyDescription, EmptyHeader, EmptyMedia, EmptyTitle } from '@/components/ui/empty';
import { api, PAGED_LIST } from '@/lib/api';
import { useAuth } from '@/lib/auth';
import { eventFormatLabel, eventStatusMeta } from '@/lib/labels';
import { formatDate, formatTime } from '@/lib/datetime';
import { Container, PageHeader } from '@/components/layout/Page';
import { QueryState } from '@/components/QueryState';
import { PATHS } from '@/paths';
import { LoadMoreButton } from '@/components/LoadMoreButton';
import { EventBanner } from '@/components/events/EventBanner';
import { StatCard } from '@/pages/organizer/StatCard';

// One page holds every event of most organizers, the stats count the loaded ones
const DASHBOARD_PAGE = { params: { query: { size: 100 } } };

export function OrganizerDashboardPage() {
  const { user } = useAuth();
  const eventsQuery = api.useInfiniteQuery('get', '/api/organizer/events', DASHBOARD_PAGE, PAGED_LIST);
  const { data } = eventsQuery;
  const list = data?.pages.flatMap((page) => page.content) ?? [];
  // Each stat shows a dash until the events load, never a zero it has not counted
  const stats = [
    ['All events', data?.pages[0]?.page.totalElements],
    ['Published', data && list.filter((e) => e.status === 'PUBLISHED').length],
    ['Drafts', data && list.filter((e) => e.status === 'DRAFT').length],
    ['Total capacity', data && list.reduce((sum, e) => sum + e.capacity, 0)],
  ] as const;

  return (
    <Container>
      <title>Organizer dashboard | qeue</title>
      <PageHeader
        title={`Welcome back, ${user?.displayName?.split(' ')[0] ?? 'organizer'}`}
        description="Create events, manage attendees, and track turnout."
        actions={
          <Link to={PATHS.organizerNewEvent} className={buttonVariants()}>
            <CalendarPlus />
            Create event
          </Link>
        }
      />

      <div className="mb-8 grid grid-cols-2 gap-4 lg:grid-cols-4">
        {stats.map(([label, value]) => (
          <StatCard key={label} label={label} value={value ?? '-'} />
        ))}
      </div>

      <h2 className="mb-4 text-base font-semibold">Your events</h2>

      <QueryState
        query={eventsQuery}
        isEmpty={list.length === 0}
        empty={
          <Empty className="border border-dashed">
            <EmptyHeader>
              <EmptyMedia variant="icon">
                <CalendarPlus />
              </EmptyMedia>
              <EmptyTitle>No events yet</EmptyTitle>
              <EmptyDescription>Create your first event to start collecting registrations.</EmptyDescription>
            </EmptyHeader>
            <EmptyContent>
              <Link to={PATHS.organizerNewEvent} className={buttonVariants()}>Create your first event</Link>
            </EmptyContent>
          </Empty>
        }
      >
        <div className="grid grid-cols-1 gap-4 md:grid-cols-2 xl:grid-cols-3">
          {list.map((e) => (
            <Link key={e.id} to={generatePath(PATHS.organizerEvent, { eventId: e.id })} className="rounded-xl outline-none focus-visible:ring-3 focus-visible:ring-ring/50">
              <Card className="h-full gap-3 transition-colors hover:bg-muted/50">
                {e.bannerImageUrl ? <EventBanner event={e} className="aspect-[16/7]" /> : null}
                <CardHeader>
                  <div className="flex flex-wrap items-center gap-2">
                    <Badge variant={eventStatusMeta[e.status].variant}>{eventStatusMeta[e.status].label}</Badge>
                    <Badge variant="secondary">{eventFormatLabel[e.eventFormat]}</Badge>
                  </div>
                  <CardTitle className="line-clamp-2">{e.title}</CardTitle>
                </CardHeader>
                <CardContent className="flex flex-col gap-1 text-sm text-muted-foreground">
                  <span className="font-mono text-xs">
                    {formatDate(e.startsAt, e.timezone)} · {formatTime(e.startsAt, e.timezone)}
                  </span>
                  <span className="flex items-center gap-1.5">
                    <MapPin className="size-3.5" />
                    <span className="truncate">
                      {e.eventFormat === 'ONLINE' ? 'Online' : `${e.venueName}, ${e.venueCity}`}
                    </span>
                  </span>
                </CardContent>
              </Card>
            </Link>
          ))}
        </div>
      </QueryState>
      <LoadMoreButton query={eventsQuery} />
    </Container>
  );
}
