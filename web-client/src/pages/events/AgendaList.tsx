import { MapPin, Mic } from 'lucide-react';
import type { Session } from '@/lib/types';
import { formatDate, formatTime } from '@/lib/datetime';
import { Item, ItemContent, ItemDescription, ItemGroup, ItemMedia, ItemTitle } from '@/components/ui/item';

/** Sessions grouped by day, sorted chronologically. */
export function AgendaList({ sessions, timezone }: { sessions: Session[]; timezone?: string }) {
  const sorted = sessions.slice().sort((a, b) => +new Date(a.startsAt) - +new Date(b.startsAt));
  const days = new Map<string, Session[]>();

  for (const s of sorted) {
    const day = formatDate(s.startsAt, timezone);
    const daySessions = days.get(day);

    if (daySessions) {
      daySessions.push(s);
    } else {
      days.set(day, [s]);
    }
  }

  return (
    <div className="flex flex-col gap-6">
      {Array.from(days, ([day, items]) => (
        <section key={day}>
          <h3 className="mb-3 text-sm font-medium text-muted-foreground">{day}</h3>
          <ItemGroup className="gap-2">
            {items.map((s) => (
              <Item key={s.id} variant="outline" className="items-start">
                <ItemMedia className="w-24 flex-col items-end font-mono text-xs">
                  <span className="text-foreground">{formatTime(s.startsAt, timezone)}</span>
                  <span className="text-muted-foreground">{formatTime(s.endsAt, timezone)}</span>
                </ItemMedia>
                <ItemContent>
                  <ItemTitle>{s.title}</ItemTitle>
                  {s.description ? <ItemDescription>{s.description}</ItemDescription> : null}
                  <div className="flex flex-wrap gap-x-4 gap-y-1 text-xs text-muted-foreground">
                    {s.roomName ? (
                      <span className="inline-flex items-center gap-1.5">
                        <MapPin className="size-3.5" />
                        {s.roomName}
                      </span>
                    ) : null}
                    {s.speakers && s.speakers.length > 0 ? (
                      <span className="inline-flex items-center gap-1.5">
                        <Mic className="size-3.5" />
                        {s.speakers.map((sp) => sp.name).join(', ')}
                      </span>
                    ) : null}
                  </div>
                </ItemContent>
              </Item>
            ))}
          </ItemGroup>
        </section>
      ))}
    </div>
  );
}
