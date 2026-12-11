import { useRef, useState, type FormEvent } from 'react';
import { ScanLine, CheckCircle2, XCircle, AlertTriangle } from 'lucide-react';
import { useQueryClient } from '@tanstack/react-query';
import { api, errorMessage } from '@/lib/api';
import { eventQueries } from '@/pages/organizer/eventQueries';
import type { CheckInResponse } from '@/lib/types';
import { formatTime } from '@/lib/datetime';
import { useEventContext } from '@/pages/organizer/eventContext';
import { Alert, AlertDescription, AlertTitle } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { Field, FieldLabel } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import {
  Item,
  ItemContent,
  ItemDescription,
  ItemGroup,
  ItemMedia,
  ItemTitle,
} from '@/components/ui/item';
import { Spinner } from '@/components/ui/spinner';

type Outcome = 'CHECKED_IN' | 'ALREADY' | 'ERROR';
interface LogEntry {
  outcome: Outcome;
  email?: string;
  message: string;
  at: string;
}

const LOG_LIMIT = 12;

function OutcomeIcon({ outcome }: { outcome: Outcome }) {
  if (outcome === 'CHECKED_IN') {
    return <CheckCircle2 />;
  }

  if (outcome === 'ALREADY') {
    return <AlertTriangle />;
  }

  return <XCircle />;
}

export function CheckInTab() {
  const { event } = useEventContext();
  const [code, setCode] = useState('');
  const [busy, setBusy] = useState(false);
  const [last, setLast] = useState<{ outcome: Outcome; data?: CheckInResponse; message: string } | null>(null);
  const [log, setLog] = useState<LogEntry[]>([]);
  const inputRef = useRef<HTMLInputElement>(null);
  const queryClient = useQueryClient();
  const queries = eventQueries(event.id);
  const checkIn = api.useMutation('post', '/api/organizer/events/{eventId}/check-in', {
    onSuccess: () =>
      Promise.all([
        queryClient.invalidateQueries({ queryKey: queries.registrations.queryKey }),
        queryClient.invalidateQueries({ queryKey: queries.analytics.queryKey }),
      ]),
  });

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    const ticketCode = code.trim();

    if (!ticketCode) {
      return;
    }

    setBusy(true);

    try {
      const res = await checkIn.mutateAsync({ params: { path: { eventId: event.id } }, body: { ticketCode } });
      const outcome: Outcome = res.firstCheckIn ? 'CHECKED_IN' : 'ALREADY';
      const message = outcome === 'CHECKED_IN' ? 'Checked in successfully' : 'Already checked in';
      setLast({ outcome, data: res, message });
      setLog((prev) => [{ outcome, email: res.attendeeEmail, message, at: res.checkedInAt }, ...prev].slice(0, LOG_LIMIT));
    } catch (err) {
      // A cancelled registration answers 409, a repeat scan answers 200 with firstCheckIn false.
      const message = errorMessage(err, 'Check-in failed.');
      const outcome: Outcome = 'ERROR';
      setLast({ outcome, message });
      setLog((prev) => [{ outcome, message, at: new Date().toISOString() }, ...prev].slice(0, LOG_LIMIT));
    } finally {
      setBusy(false);
      setCode('');
      inputRef.current?.focus();
    }
  };

  return (
    <div className="grid grid-cols-1 gap-6 lg:grid-cols-2">
      <Card>
        <CardHeader>
          <CardTitle>Check-in</CardTitle>
          <CardDescription>Enter or scan an attendee's ticket code to check them in.</CardDescription>
        </CardHeader>
        <CardContent className="flex flex-col gap-5">
          <form onSubmit={(e) => void submit(e)}>
            <Field>
              <FieldLabel htmlFor="ticket-code">Ticket code</FieldLabel>
              <div className="flex gap-2">
                <Input
                  id="ticket-code"
                  ref={inputRef}
                  value={code}
                  onChange={(e) => setCode(e.target.value.toUpperCase())}
                  placeholder="K7QM2XWJ4RT5HN3B"
                  // eslint-disable-next-line jsx-a11y-x/no-autofocus -- staff scan tickets straight into this field
                  autoFocus
                  autoComplete="off"
                  className="font-mono tracking-widest"
                />
                <Button type="submit" disabled={busy}>
                  {busy ? <Spinner data-icon="inline-start" aria-hidden /> : <ScanLine data-icon="inline-start" />}
                  Check in
                </Button>
              </div>
            </Field>
          </form>

          {last ? (
            <Alert role="status" variant={last.outcome === 'ERROR' ? 'destructive' : 'default'}>
              <OutcomeIcon outcome={last.outcome} />
              <AlertTitle>{last.message}</AlertTitle>
              {last.data ? (
                <AlertDescription>
                  {last.data.attendeeEmail} · {formatTime(last.data.checkedInAt, event.timezone)}
                </AlertDescription>
              ) : null}
            </Alert>
          ) : null}
        </CardContent>
      </Card>

      <Card>
        <CardHeader>
          <CardTitle>Recent activity</CardTitle>
          <CardDescription>Check-ins from this session.</CardDescription>
        </CardHeader>
        <CardContent>
          {log.length === 0 ? (
            <p className="py-8 text-center text-sm text-muted-foreground">No check-ins yet this session.</p>
          ) : (
            <ItemGroup>
              {log.map((entry, i) => (
                <Item key={i} size="xs" className={entry.outcome === 'ERROR' ? 'text-destructive' : undefined}>
                  <ItemMedia variant="icon"><OutcomeIcon outcome={entry.outcome} /></ItemMedia>
                  <ItemContent>
                    <ItemTitle>{entry.email ?? entry.message}</ItemTitle>
                    {entry.email ? <ItemDescription>{entry.message}</ItemDescription> : null}
                  </ItemContent>
                  <span className="text-xs text-muted-foreground">{formatTime(entry.at, event.timezone)}</span>
                </Item>
              ))}
            </ItemGroup>
          )}
        </CardContent>
      </Card>
    </div>
  );
}
