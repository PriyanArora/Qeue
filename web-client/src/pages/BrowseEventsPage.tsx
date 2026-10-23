import { useMemo, useState } from 'react';
import { AlertCircle, CalendarX2, Search } from 'lucide-react';
import { eventsApi } from '../lib/api';
import { useApi } from '../hooks/useApi';
import type { EventFormat } from '../lib/types';
import { eventFormatLabel, isKeyOf } from '../lib/format';
import { Container, PageHeader } from '../components/layout/Page';
import { EventCard, EventCardSkeleton } from '../components/events/EventCard';
import { Alert, AlertAction, AlertTitle } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Empty, EmptyDescription, EmptyHeader, EmptyMedia, EmptyTitle } from '@/components/ui/empty';
import { InputGroup, InputGroupAddon, InputGroupInput } from '@/components/ui/input-group';
import { NativeSelect, NativeSelectOption } from '@/components/ui/native-select';

const FORMATS: EventFormat[] = ['IN_PERSON', 'ONLINE', 'HYBRID'];

export function BrowseEventsPage() {
  const { data, initialLoading, error, reload } = useApi((signal) => eventsApi.listPublished(signal), []);
  const [query, setQuery] = useState('');
  const [format, setFormat] = useState<EventFormat | 'ALL'>('ALL');
  const [category, setCategory] = useState('ALL');

  const categories = useMemo(
    () => Array.from(new Set((data ?? []).map((e) => e.category).filter(Boolean))).sort(),
    [data],
  );

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    return (data ?? [])
      .filter((e) => format === 'ALL' || e.eventFormat === format)
      .filter((e) => category === 'ALL' || e.category === category)
      .filter(
        (e) =>
          !q ||
          e.title.toLowerCase().includes(q) ||
          e.venueCity.toLowerCase().includes(q) ||
          e.category.toLowerCase().includes(q),
      )
      .sort((a, b) => +new Date(a.startsAt) - +new Date(b.startsAt));
  }, [data, query, format, category]);

  return (
    <Container>
      <title>Browse events | qeue</title>
      <PageHeader
        title="Browse events"
        description="Find published events to register for. Filter by format, category, or search."
      />

      <div className="mb-8 flex flex-col gap-3 sm:flex-row">
        <InputGroup className="sm:flex-1">
          <InputGroupAddon align="inline-start">
            <Search />
          </InputGroupAddon>
          <InputGroupInput
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder="Search by title, city, or category"
            aria-label="Search events"
          />
        </InputGroup>
        <NativeSelect
          value={format}
          onChange={(e) => setFormat(isKeyOf(eventFormatLabel, e.target.value) ? e.target.value : 'ALL')}
          aria-label="Filter by format"
          className="sm:w-44"
        >
          <NativeSelectOption value="ALL">All formats</NativeSelectOption>
          {FORMATS.map((f) => (
            <NativeSelectOption key={f} value={f}>
              {eventFormatLabel[f]}
            </NativeSelectOption>
          ))}
        </NativeSelect>
        <NativeSelect
          value={category}
          onChange={(e) => setCategory(e.target.value)}
          aria-label="Filter by category"
          className="sm:w-48"
        >
          <NativeSelectOption value="ALL">All categories</NativeSelectOption>
          {categories.map((c) => (
            <NativeSelectOption key={c} value={c}>
              {c}
            </NativeSelectOption>
          ))}
        </NativeSelect>
      </div>

      {initialLoading ? (
        <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
          {Array.from({ length: 6 }, (_, i) => (
            <EventCardSkeleton key={i} />
          ))}
        </div>
      ) : error ? (
        <Alert variant="destructive">
          <AlertCircle />
          <AlertTitle>{error}</AlertTitle>
          <AlertAction>
            <Button variant="outline" size="xs" onClick={reload}>
              Retry
            </Button>
          </AlertAction>
        </Alert>
      ) : filtered.length === 0 ? (
        <Empty className="border">
          <EmptyHeader>
            <EmptyMedia variant="icon">
              <CalendarX2 />
            </EmptyMedia>
            <EmptyTitle>{data && data.length > 0 ? 'No events match your filters' : 'No published events yet'}</EmptyTitle>
            <EmptyDescription>
              {data && data.length > 0
                ? 'Try clearing your search or changing the format and category.'
                : 'Check back soon. Organizers are still preparing events.'}
            </EmptyDescription>
          </EmptyHeader>
        </Empty>
      ) : (
        <>
          <p className="mb-4 text-sm text-muted-foreground">
            {filtered.length} {filtered.length === 1 ? 'event' : 'events'}
          </p>
          <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
            {filtered.map((e) => (
              <EventCard key={e.id} event={e} />
            ))}
          </div>
        </>
      )}
    </Container>
  );
}
