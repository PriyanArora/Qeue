import { generatePath, Link } from 'react-router';
import { AlertCircle, CalendarPlus, MapPin } from 'lucide-react';
import { Alert, AlertAction, AlertDescription, AlertTitle } from '@/components/ui/alert';
import { Badge } from '@/components/ui/badge';
import { Button, buttonVariants } from '@/components/ui/button';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { Empty, EmptyContent, EmptyDescription, EmptyHeader, EmptyMedia, EmptyTitle } from '@/components/ui/empty';
import { api, errorMessage, PAGED_LIST } from '@/lib/api';
import { useAuth } from '@/lib/auth';
import { eventFormatLabel, eventStatusMeta } from '@/lib/labels';
import { formatDate, formatTime } from '@/lib/datetime';
import { Container, PageHeader, PageLoading } from '@/components/layout/Page';
import { PATHS } from '@/paths';
import { LoadMoreButton } from '@/components/LoadMoreButton';

// One page holds every event of most organizers, the stats count the loaded ones
const DASHBOARD_PAGE = { params: { query: { size: 100 } } };

export function OrganizerDashboardPage() {
  const { user } = useAuth();
  const eventsQuery = api.useInfiniteQuery('get', '/api/organizer/events', DASHBOARD_PAGE, PAGED_LIST);
  const { data, isPending, error, refetch } = eventsQuery;

  const list = data?.pages.flatMap((page) => page.content) ?? [];
  const stats = [
    ['All events', data?.pages[0]?.page.totalElements ?? 0],
    ['Published', list.filter((e) => e.status === 'PUBLISHED').length],
    ['Drafts', list.filter((e) => e.status === 'DRAFT').length],
    ['Total capacity', list.reduce((sum, e) => sum + (e.capacity || 0), 0)],
  ] as const;
  const sorted = list.slice().sort((a, b) => +new Date(b.startsAt) - +new Date(a.startsAt));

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
          <Card key={label} size="sm">
            <CardHeader>
              <CardDescription>{label}</CardDescription>
              <CardTitle className="tabular-nums">{value}</CardTitle>
            </CardHeader>
          </Card>
        ))}
      </div>

      <h2 className="mb-4 text-base font-semibold">Your events</h2>

      {isPending ? (
        <PageLoading />
      ) : error ? (
        <Alert variant="destructive">
          <AlertCircle />
          <AlertTitle>Could not load your events</AlertTitle>
          <AlertDescription>{errorMessage(error, 'Something went wrong.')}</AlertDescription>
          <AlertAction>
            <Button variant="outline" size="xs" onClick={() => void refetch()}>
              Retry
            </Button>
          </AlertAction>
        </Alert>
      ) : sorted.length === 0 ? (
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
      ) : (
        <div className="grid grid-cols-1 gap-4 md:grid-cols-2 xl:grid-cols-3">
          {sorted.map((e) => (
            <Link key={e.id} to={generatePath(PATHS.organizerEvent, { eventId: e.id })} className="rounded-xl outline-none focus-visible:ring-3 focus-visible:ring-ring/50">
              <Card className="h-full gap-3 transition-colors hover:bg-muted/50">
                {e.bannerImageUrl ? (
                  <img src={e.bannerImageUrl} alt="" loading="lazy" className="aspect-[16/7] w-full object-cover" />
                ) : null}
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
      )}
      <LoadMoreButton query={eventsQuery} />
    </Container>
  );
}
