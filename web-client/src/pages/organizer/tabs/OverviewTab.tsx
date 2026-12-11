import type { ReactNode } from 'react';
import { Link } from 'react-router';
import { ChevronRight } from 'lucide-react';
import { Badge } from '@/components/ui/badge';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { Item, ItemActions, ItemContent, ItemGroup, ItemMedia, ItemSeparator, ItemTitle } from '@/components/ui/item';
import { organizerApi } from '@/lib/api';
import { useApi } from '@/hooks/useApi';
import { useEventContext } from '@/pages/organizer/eventContext';
import { eventFormatLabel } from '@/lib/labels';
import { formatDateTime } from '@/lib/datetime';
import { EVENT_TABS } from '@/paths';

export function OverviewTab() {
  const { event } = useEventContext();
  const { data: analytics } = useApi((s) => organizerApi.analytics(event.id, s), [event.id]);
  const { data: types } = useApi((s) => organizerApi.types(event.id, s), [event.id]);
  const { data: questions } = useApi((s) => organizerApi.questions(event.id, s), [event.id]);
  const { data: speakers } = useApi((s) => organizerApi.speakers(event.id, s), [event.id]);
  const { data: sessions } = useApi((s) => organizerApi.sessions(event.id, s), [event.id]);
  const { data: surveys } = useApi((s) => organizerApi.surveys(event.id, s), [event.id]);

  const stats = [
    ['Confirmed', analytics?.confirmedRegistrations],
    ['Seats left', analytics?.availableSeats],
    ['Checked in', analytics?.checkIns],
    ['No-shows', analytics?.noShows],
  ] as const;

  const checklist = [
    { label: 'Registration types', count: types?.length, to: EVENT_TABS.registration.to },
    { label: 'Registration questions', count: questions?.length, to: EVENT_TABS.registration.to },
    { label: 'Speakers', count: speakers?.length, to: EVENT_TABS.agenda.to },
    { label: 'Agenda sessions', count: sessions?.length, to: EVENT_TABS.agenda.to },
    { label: 'Surveys', count: surveys?.length, to: EVENT_TABS.surveys.to },
  ];

  return (
    <div className="grid grid-cols-1 gap-6 lg:grid-cols-3">
      <div className="flex flex-col gap-6 lg:col-span-2">
        <div className="grid grid-cols-2 gap-4 lg:grid-cols-4">
          {stats.map(([label, value]) => (
            <Card key={label} size="sm">
              <CardHeader>
                <CardDescription>{label}</CardDescription>
                <CardTitle className="tabular-nums">{value ?? '-'}</CardTitle>
              </CardHeader>
            </Card>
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
                <div key={c.label}>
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
      </div>

      <Card className="h-fit">
        {event.bannerImageUrl ? (
          <img src={event.bannerImageUrl} alt="" loading="lazy" className="aspect-video w-full object-cover" />
        ) : null}
        <CardHeader>
          <CardTitle>About this event</CardTitle>
        </CardHeader>
        <CardContent className="flex flex-col gap-3 text-sm">
          <Row label="Format">{eventFormatLabel[event.eventFormat]}</Row>
          <Row label="Category">{event.category}</Row>
          <Row label="Capacity">{event.capacity}</Row>
          <Row label="Venue">
            {event.eventFormat === 'ONLINE' ? 'Online' : `${event.venueName}, ${event.venueCity}`}
          </Row>
          <Row label="Created">{formatDateTime(event.createdAt)}</Row>
          <Row label="Updated">{formatDateTime(event.updatedAt)}</Row>
        </CardContent>
      </Card>
    </div>
  );
}

function Row({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div className="flex items-center justify-between gap-4">
      <span className="text-muted-foreground">{label}</span>
      <span className="text-right font-medium">{children}</span>
    </div>
  );
}
