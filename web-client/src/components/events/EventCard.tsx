import { generatePath, Link } from 'react-router';
import { CalendarDays, MapPin, Users } from 'lucide-react';
import type { EventSummary } from '@/lib/types';
import { eventFormatLabel } from '@/lib/labels';
import { formatDate, formatTime } from '@/lib/datetime';
import { AspectRatio } from '@/components/ui/aspect-ratio';
import { Badge } from '@/components/ui/badge';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { Skeleton } from '@/components/ui/skeleton';
import { EventBanner } from '@/components/events/EventBanner';
import { PATHS } from '@/paths';

export function EventCard({ event }: { event: EventSummary }) {
  const location =
    event.eventFormat === 'ONLINE' ? 'Online event' : `${event.venueName}, ${event.venueCity}`;
  return (
    <Link to={generatePath(PATHS.event, { eventId: event.id })} className="block rounded-xl focus-visible:outline-none focus-visible:ring-3 focus-visible:ring-ring/50">
      <Card className="h-full pt-0 transition-colors hover:bg-muted/40">
        <AspectRatio ratio={16 / 9}>
          <EventBanner event={event} className="rounded-t-xl" />
          <Badge variant="secondary" className="absolute top-3 right-3">
            {eventFormatLabel[event.eventFormat]}
          </Badge>
        </AspectRatio>
        <CardHeader>
          <CardDescription>{event.category}</CardDescription>
          <CardTitle className="line-clamp-2">{event.title}</CardTitle>
        </CardHeader>
        <CardContent className="flex flex-col gap-1.5 text-muted-foreground">
          <span className="flex items-center gap-2">
            <CalendarDays className="size-4 shrink-0" />
            {formatDate(event.startsAt, event.timezone)} · {formatTime(event.startsAt, event.timezone)}
          </span>
          <span className="flex items-center gap-2">
            <MapPin className="size-4 shrink-0" />
            <span className="truncate">{location}</span>
          </span>
          <span className="flex items-center gap-2">
            <Users className="size-4 shrink-0" />
            {event.capacity} capacity
          </span>
        </CardContent>
      </Card>
    </Link>
  );
}

function EventCardSkeleton() {
  return (
    <Card className="pt-0">
      <Skeleton className="aspect-video w-full rounded-b-none" />
      <CardHeader>
        <Skeleton className="h-3 w-20" />
        <Skeleton className="h-4 w-full" />
      </CardHeader>
      <CardContent className="flex flex-col gap-2">
        <Skeleton className="h-3 w-2/3" />
        <Skeleton className="h-3 w-1/2" />
      </CardContent>
    </Card>
  );
}

/** A grid of `count` card placeholders while events load. */
export function EventCardGridSkeleton({ count }: { count: number }) {
  return (
    <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
      {Array.from({ length: count }, (_, i) => (
        <EventCardSkeleton key={i} />
      ))}
    </div>
  );
}
