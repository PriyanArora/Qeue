import { Link } from 'react-router';
import { ChevronRight } from 'lucide-react';
import { Badge } from '@/components/ui/badge';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { Item, ItemActions, ItemContent, ItemGroup, ItemMedia, ItemSeparator, ItemTitle } from '@/components/ui/item';
import { useQuery } from '@tanstack/react-query';
import { eventQueries } from '@/pages/organizer/eventQueries';
import { useEventContext } from '@/pages/organizer/eventContext';
import { eventFormatLabel } from '@/lib/labels';
import { formatDateTime } from '@/lib/datetime';
import { EVENT_TABS } from '@/paths';
import { DetailRow } from '@/components/DetailRow';
import { allLoads, QueryState } from '@/components/QueryState';
import { EventBanner } from '@/components/events/EventBanner';
import { StatCard } from '@/pages/organizer/StatCard';

export function OverviewTab() {
  const { event } = useEventContext();
  const queries = eventQueries(event.id);
  const analyticsLoad = useQuery(queries.analytics);
  const typesLoad = useQuery(queries.types);
  const questionsLoad = useQuery(queries.questions);
  const speakersLoad = useQuery(queries.speakers);
  const sessionsLoad = useQuery(queries.sessions);
  const surveysLoad = useQuery(queries.surveys);
  const loads = allLoads([analyticsLoad, typesLoad, questionsLoad, speakersLoad, sessionsLoad, surveysLoad]);
  const analytics = analyticsLoad.data;

  const stats = [
    ['Confirmed', analytics?.confirmedRegistrations],
    ['Seats left', analytics?.availableSeats],
    ['Checked in', analytics?.checkIns],
    ['No-shows', analytics?.noShows],
  ] as const;

  const checklist = [
    { label: 'Registration types', count: typesLoad.data?.length, to: EVENT_TABS.registration.to },
    { label: 'Registration questions', count: questionsLoad.data?.length, to: EVENT_TABS.registration.to },
    { label: 'Speakers', count: speakersLoad.data?.length, to: EVENT_TABS.agenda.to },
    { label: 'Agenda sessions', count: sessionsLoad.data?.length, to: EVENT_TABS.agenda.to },
    { label: 'Surveys', count: surveysLoad.data?.length, to: EVENT_TABS.surveys.to },
  ];

  return (
    <div className="grid grid-cols-1 gap-6 lg:grid-cols-3">
      <div className="flex flex-col gap-6 lg:col-span-2">
        <QueryState query={loads}>
          <div className="grid grid-cols-2 gap-4 lg:grid-cols-4">
            {stats.map(([label, value]) => (
              <StatCard key={label} label={label} value={value ?? '-'} />
            ))}
          </div>

          <Card>
            <CardHeader>
              <CardTitle>Setup checklist</CardTitle>
              <CardDescription>Build out your event before publishing.</CardDescription>
            </CardHeader>
            <CardContent>
              <ItemGroup>
                {checklist.map((c, i) => (
                  <div key={c.label} role="listitem">
                    {i > 0 ? <ItemSeparator /> : null}
                    <Item render={<Link to={c.to} />}>
                      <ItemMedia className="font-mono text-xs text-muted-foreground">
                        {String(i + 1).padStart(2, '0')}
                      </ItemMedia>
                      <ItemContent>
                        <ItemTitle>{c.label}</ItemTitle>
                      </ItemContent>
                      <ItemActions>
                        <Badge variant={c.count ? 'default' : 'outline'}>{c.count ?? '-'}</Badge>
                        <ChevronRight className="size-4 text-muted-foreground" />
                      </ItemActions>
                    </Item>
                  </div>
                ))}
              </ItemGroup>
            </CardContent>
          </Card>
        </QueryState>
      </div>

      <Card className="h-fit">
        {event.bannerImageUrl ? <EventBanner event={event} className="aspect-video" /> : null}
        <CardHeader>
          <CardTitle>About this event</CardTitle>
        </CardHeader>
        <CardContent>
          <dl className="flex flex-col gap-3 text-sm">
            <DetailRow label="Format">{eventFormatLabel[event.eventFormat]}</DetailRow>
            <DetailRow label="Category">{event.category}</DetailRow>
            <DetailRow label="Capacity">{event.capacity}</DetailRow>
            <DetailRow label="Venue">
              {event.eventFormat === 'ONLINE' ? 'Online' : `${event.venueName}, ${event.venueCity}`}
            </DetailRow>
            <DetailRow label="Created">{formatDateTime(event.createdAt)}</DetailRow>
            <DetailRow label="Updated">{formatDateTime(event.updatedAt)}</DetailRow>
          </dl>
        </CardContent>
      </Card>
    </div>
  );
}
