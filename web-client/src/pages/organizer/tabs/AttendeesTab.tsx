import { useEffect, useMemo, useState } from 'react';
import { Search, Download, Users, Eye } from 'lucide-react';
import { toast } from 'sonner';
import { useQuery } from '@tanstack/react-query';
import { api, client, errorMessage } from '@/lib/api';
import { eventQueries } from '@/pages/organizer/eventQueries';
import type {
  Registration,
  RegistrationListParams,
  RegistrationStatus,
} from '@/lib/types';
import { checkInMeta, registrationStatusMeta, countLabel } from '@/lib/labels';
import { formatDateTime } from '@/lib/datetime';
import { useEventContext } from '@/pages/organizer/eventContext';
import { PageLoading } from '@/components/layout/Page';
import { Alert, AlertAction, AlertTitle } from '@/components/ui/alert';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Card } from '@/components/ui/card';
import { Empty, EmptyDescription, EmptyHeader, EmptyMedia, EmptyTitle } from '@/components/ui/empty';
import { InputGroup, InputGroupAddon, InputGroupInput } from '@/components/ui/input-group';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select';
import {
  Sheet,
  SheetContent,
  SheetDescription,
  SheetHeader,
  SheetTitle,
} from '@/components/ui/sheet';
import { Spinner } from '@/components/ui/spinner';
import { Table, TableBody, TableCell, TableHead, TableHeader, TableRow } from '@/components/ui/table';

type Sort = NonNullable<RegistrationListParams['sort']>;

const SORTS: { value: Sort; label: string }[] = [
  { value: 'createdAtDesc', label: 'Newest first' },
  { value: 'createdAtAsc', label: 'Oldest first' },
  { value: 'emailAsc', label: 'Email A–Z' },
  { value: 'emailDesc', label: 'Email Z–A' },
  { value: 'statusAsc', label: 'Status A–Z' },
  { value: 'statusDesc', label: 'Status Z–A' },
];

const REGISTRATION_STATUSES: RegistrationStatus[] = ['CONFIRMED', 'CANCELLED'];

const STATUSES: { value: RegistrationStatus | null; label: string }[] = [
  { value: null, label: 'All statuses' },
  ...REGISTRATION_STATUSES.map((value) => ({ value, label: registrationStatusMeta[value].label })),
];

const SEARCH_DEBOUNCE_MS = 300;

export function AttendeesTab() {
  const { event } = useEventContext();

  const [status, setStatus] = useState<RegistrationStatus | null>(null);
  const [typeId, setTypeId] = useState<string | null>(null);
  const [query, setQuery] = useState('');
  const [debouncedQuery, setDebouncedQuery] = useState('');
  const [sort, setSort] = useState<Sort>('createdAtDesc');
  const [detail, setDetail] = useState<Registration | null>(null);
  const [exporting, setExporting] = useState(false);

  useEffect(() => {
    const timer = setTimeout(() => setDebouncedQuery(query.trim()), SEARCH_DEBOUNCE_MS);
    return () => clearTimeout(timer);
  }, [query]);

  // The query key hashes these by value, so a new object per render is the same key.
  const params: RegistrationListParams = {
    status: status ?? undefined,
    registrationTypeId: typeId ?? undefined,
    query: debouncedQuery || undefined,
    sort,
  };

  const queries = eventQueries(event.id);
  const { data: types } = useQuery(queries.types);
  const { data: questions } = useQuery(queries.questions);
  const { data, isPending, error, refetch } = api.useQuery('get', '/api/organizer/events/{eventId}/registrations', {
    params: { path: { eventId: event.id }, query: params },
  });

  const typeItems = useMemo(
    () => [{ value: null, label: 'All types' }, ...(types ?? []).map((t) => ({ value: t.id, label: t.name }))],
    [types],
  );

  const questionText = useMemo(
    () => new Map((questions ?? []).map((q) => [q.id, q.questionText])),
    [questions],
  );

  const exportCsv = async () => {
    setExporting(true);

    try {
      const { data: blob } = await client.GET('/api/organizer/events/{eventId}/registrations/export.csv', {
        params: { path: { eventId: event.id } },
        parseAs: 'blob',
      });
      // An empty body comes back as no data, which downloads as an empty file.
      const url = URL.createObjectURL(blob ?? new Blob());
      const a = document.createElement('a');
      a.href = url;
      a.download = `registrations-${event.id}.csv`;
      document.body.appendChild(a);
      a.click();
      a.remove();
      URL.revokeObjectURL(url);
      toast.success('CSV downloaded.');
    } catch (err) {
      toast.error(errorMessage(err, 'Could not export CSV.'));
    } finally {
      setExporting(false);
    }
  };

  const rows = data ?? [];

  return (
    <div className="flex flex-col gap-5">
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div>
          <h2 className="text-lg font-semibold tracking-tight">Attendees</h2>
          <p className="text-sm text-muted-foreground">
            Everyone registered for this event. Filter, search, and export the list.
          </p>
        </div>
        <Button size="sm" variant="outline" onClick={() => void exportCsv()} disabled={exporting}>
          {exporting ? <Spinner data-icon="inline-start" aria-hidden /> : <Download data-icon="inline-start" />}
          Export CSV
        </Button>
      </div>

      <div className="flex flex-col gap-3 lg:flex-row lg:items-center">
        <InputGroup className="lg:flex-1">
          <InputGroupAddon>
            <Search />
          </InputGroupAddon>
          <InputGroupInput
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder="Search name or email"
            aria-label="Search attendees"
          />
        </InputGroup>
        <div className="flex flex-wrap items-center gap-2">
          <Select items={STATUSES} value={status} onValueChange={setStatus}>
            <SelectTrigger aria-label="Filter by status">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {STATUSES.map((s) => (
                <SelectItem key={s.label} value={s.value}>{s.label}</SelectItem>
              ))}
            </SelectContent>
          </Select>
          <Select items={typeItems} value={typeId} onValueChange={setTypeId}>
            <SelectTrigger aria-label="Filter by registration type">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {typeItems.map((t) => (
                <SelectItem key={t.label} value={t.value}>{t.label}</SelectItem>
              ))}
            </SelectContent>
          </Select>
          <Select items={SORTS} value={sort} onValueChange={(v) => {
            if (v) {
              setSort(v);
            }
          }}>
            <SelectTrigger aria-label="Sort">
              <SelectValue />
            </SelectTrigger>
            <SelectContent>
              {SORTS.map((s) => (
                <SelectItem key={s.value} value={s.value}>{s.label}</SelectItem>
              ))}
            </SelectContent>
          </Select>
        </div>
      </div>

      {isPending ? (
        <PageLoading />
      ) : error ? (
        <Alert variant="destructive">
          <AlertTitle>{errorMessage(error, 'Something went wrong.')}</AlertTitle>
          <AlertAction>
            <Button size="xs" variant="outline" onClick={() => void refetch()}>Retry</Button>
          </AlertAction>
        </Alert>
      ) : rows.length === 0 ? (
        <Empty>
          <EmptyHeader>
            <EmptyMedia variant="icon"><Users /></EmptyMedia>
            <EmptyTitle>No attendees found</EmptyTitle>
            <EmptyDescription>No registrations match your current filters.</EmptyDescription>
          </EmptyHeader>
        </Empty>
      ) : (
        <Card className="py-0">
          <Table>
            <TableHeader>
              <TableRow>
                <TableHead>Attendee</TableHead>
                <TableHead className="hidden md:table-cell">Type</TableHead>
                <TableHead>Status</TableHead>
                <TableHead className="hidden md:table-cell">Check-in</TableHead>
                <TableHead className="hidden md:table-cell">Registered</TableHead>
                <TableHead className="w-10" />
              </TableRow>
            </TableHeader>
            <TableBody>
              {rows.map((r) => (
                <TableRow key={r.registrationId}>
                  <TableCell>
                    <p className="font-medium">{r.attendeeDisplayNameSnapshot}</p>
                    <p className="text-xs text-muted-foreground">{r.attendeeEmail}</p>
                  </TableCell>
                  <TableCell className="hidden md:table-cell">{r.registrationTypeNameSnapshot ?? '-'}</TableCell>
                  <TableCell><Badge variant={registrationStatusMeta[r.status].variant}>{registrationStatusMeta[r.status].label}</Badge></TableCell>
                  <TableCell className="hidden md:table-cell"><Badge variant={checkInMeta[r.checkInStatus].variant}>{checkInMeta[r.checkInStatus].label}</Badge></TableCell>
                  <TableCell className="hidden text-xs text-muted-foreground md:table-cell">{formatDateTime(r.createdAt)}</TableCell>
                  <TableCell className="text-right">
                    <Button size="icon-sm" variant="ghost" onClick={() => setDetail(r)} aria-label={`View details for ${r.attendeeEmail}`}>
                      <Eye />
                    </Button>
                  </TableCell>
                </TableRow>
              ))}
            </TableBody>
          </Table>
        </Card>
      )}

      {rows.length > 0 ? <p className="text-xs text-muted-foreground">{countLabel(rows.length, 'registration')}</p> : null}

      <Sheet open={detail !== null} onOpenChange={(open) => {
        if (!open) {
          setDetail(null);
        }
      }}>
        <SheetContent>
          {detail ? <RegistrationDetail registration={detail} questionText={questionText} /> : null}
        </SheetContent>
      </Sheet>
    </div>
  );
}

function RegistrationDetail({
  registration,
  questionText,
}: {
  registration: Registration;
  questionText: Map<string, string>;
}) {
  const statusMeta = registrationStatusMeta[registration.status];
  const checkMeta = checkInMeta[registration.checkInStatus];
  return (
    <>
      <SheetHeader>
        <SheetTitle>Registration detail</SheetTitle>
        <SheetDescription>{registration.attendeeEmail}</SheetDescription>
      </SheetHeader>
      <div className="flex flex-col gap-4 px-4">
        <dl className="grid grid-cols-2 gap-3">
          <Info label="Name">{registration.attendeeDisplayNameSnapshot}</Info>
          <Info label="Email">{registration.attendeeEmail}</Info>
          <Info label="Type">{registration.registrationTypeNameSnapshot ?? '-'}</Info>
          <Info label="Registered">{formatDateTime(registration.createdAt)}</Info>
        </dl>
        <div className="flex flex-wrap gap-2">
          <Badge variant={statusMeta.variant}>{statusMeta.label}</Badge>
          <Badge variant={checkMeta.variant}>{checkMeta.label}</Badge>
        </div>
        {registration.checkedInAt ? (
          <p className="text-sm text-muted-foreground">Checked in at {formatDateTime(registration.checkedInAt)}</p>
        ) : null}
        {registration.cancelledAt ? (
          <p className="text-sm text-destructive">Cancelled at {formatDateTime(registration.cancelledAt)}</p>
        ) : null}
        {registration.answers.length > 0 ? (
          <div>
            <p className="mb-2 text-xs font-medium uppercase tracking-wide text-muted-foreground">Answers</p>
            <ul className="flex flex-col gap-2">
              {registration.answers.map((a) => (
                <li key={a.questionId} className="rounded-lg bg-muted/50 px-3 py-2">
                  <p className="text-xs text-muted-foreground">{questionText.get(a.questionId) ?? 'Question'}</p>
                  <p className="text-sm">{a.answerText}</p>
                </li>
              ))}
            </ul>
          </div>
        ) : null}
      </div>
    </>
  );
}

function Info({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <div>
      <dt className="text-xs font-medium uppercase tracking-wide text-muted-foreground">{label}</dt>
      <dd className="mt-0.5 break-words text-sm font-medium">{children}</dd>
    </div>
  );
}
