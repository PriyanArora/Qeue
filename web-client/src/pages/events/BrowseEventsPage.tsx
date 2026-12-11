import { useMemo } from 'react';
import { CalendarX2, Search } from 'lucide-react';
import { PAGED_LIST, publicApi } from '@/lib/api';
import { useSearchFilters } from '@/hooks/useSearchFilters';
import { QueryState } from '@/components/QueryState';
import { EVENT_FORMATS, eventFormatLabel, isKeyOf, countLabel } from '@/lib/labels';
import { Container, PageHeader } from '@/components/layout/Page';
import { LoadMoreButton } from '@/components/LoadMoreButton';
import { EventCard, EventCardGridSkeleton } from '@/components/events/EventCard';
import { Empty, EmptyDescription, EmptyHeader, EmptyMedia, EmptyTitle } from '@/components/ui/empty';
import { InputGroup, InputGroupAddon, InputGroupInput } from '@/components/ui/input-group';
import { NativeSelect, NativeSelectOption } from '@/components/ui/native-select';

const LOADING_CARDS = 6;
const ALL = 'ALL';

export function BrowseEventsPage() {
  const eventsQuery = publicApi.useInfiniteQuery('get', '/api/events', {}, PAGED_LIST);
  const data = useMemo(() => eventsQuery.data?.pages.flatMap((page) => page.content), [eventsQuery.data]);
  const [filters, setFilter] = useSearchFilters();
  const query = filters.get('q') ?? '';
  const formatParam = filters.get('format') ?? '';
  const format = isKeyOf(eventFormatLabel, formatParam) ? formatParam : ALL;
  const category = filters.get('category') ?? ALL;

  const categories = useMemo(() => Array.from(new Set((data ?? []).map((e) => e.category))).sort(), [data]);

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    return (data ?? [])
      .filter((e) => format === ALL || e.eventFormat === format)
      .filter((e) => category === ALL || e.category === category)
      .filter(
        (e) =>
          !q ||
          e.title.toLowerCase().includes(q) ||
          e.venueCity.toLowerCase().includes(q) ||
          e.category.toLowerCase().includes(q),
      );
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
            onChange={(e) => setFilter('q', e.target.value)}
            placeholder="Search by title, city, or category"
            aria-label="Search events"
          />
        </InputGroup>
        <NativeSelect
          value={format}
          onChange={(e) => setFilter('format', isKeyOf(eventFormatLabel, e.target.value) ? e.target.value : null)}
          aria-label="Filter by format"
          className="sm:w-44"
        >
          <NativeSelectOption value={ALL}>All formats</NativeSelectOption>
          {EVENT_FORMATS.map((f) => (
            <NativeSelectOption key={f} value={f}>
              {eventFormatLabel[f]}
            </NativeSelectOption>
          ))}
        </NativeSelect>
        <NativeSelect
          value={category}
          onChange={(e) => setFilter('category', e.target.value === ALL ? null : e.target.value)}
          aria-label="Filter by category"
          className="sm:w-48"
        >
          <NativeSelectOption value={ALL}>All categories</NativeSelectOption>
          {categories.map((c) => (
            <NativeSelectOption key={c} value={c}>
              {c}
            </NativeSelectOption>
          ))}
        </NativeSelect>
      </div>

      <QueryState
        query={eventsQuery}
        isEmpty={filtered.length === 0}
        loading={<EventCardGridSkeleton count={LOADING_CARDS} />}
        empty={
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
        }
      >
        <p className="mb-4 text-sm text-muted-foreground">
          {countLabel(filtered.length, 'event')}
        </p>
        <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
          {filtered.map((e) => (
            <EventCard key={e.id} event={e} />
          ))}
        </div>
        <LoadMoreButton query={eventsQuery} />
      </QueryState>
    </Container>
  );
}
