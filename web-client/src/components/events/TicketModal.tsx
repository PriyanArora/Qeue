import { useEffect, useState } from 'react';
import { AlertCircleIcon, CheckIcon, CopyIcon, TicketIcon } from 'lucide-react';
import { registrationsApi, ApiError } from '../../lib/api';
import type { Registration, Ticket } from '../../lib/types';
import { formatDateTime } from '../../lib/format';
import { PageLoading } from '@/components/layout/Page';
import { Alert, AlertTitle } from '@/components/ui/alert';
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogHeader,
  DialogTitle,
} from '@/components/ui/dialog';
import { Field, FieldDescription, FieldLabel } from '@/components/ui/field';
import {
  InputGroup,
  InputGroupAddon,
  InputGroupButton,
  InputGroupInput,
} from '@/components/ui/input-group';
import { Item, ItemContent, ItemDescription, ItemMedia, ItemTitle } from '@/components/ui/item';

/** Shows the ticket code of a confirmed registration; the code is the same on every view. */
export function TicketModal({
  registration,
  open,
  onClose,
}: {
  registration: Registration | null;
  open: boolean;
  onClose: () => void;
}) {
  const [ticket, setTicket] = useState<Ticket | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [copied, setCopied] = useState(false);

  useEffect(() => {
    if (!open || !registration) return;
    setTicket(null);
    setError(null);
    let cancelled = false;
    registrationsApi
      .ticket(registration.registrationId)
      .then((t) => !cancelled && setTicket(t))
      .catch((err) =>
        !cancelled && setError(err instanceof ApiError ? err.message : 'Could not load ticket.'),
      );
    return () => {
      cancelled = true;
    };
  }, [open, registration]);

  const copy = () => {
    if (!ticket) return;
    navigator.clipboard?.writeText(ticket.ticketCode);
    setCopied(true);
    setTimeout(() => setCopied(false), 1800);
  };

  return (
    <Dialog open={open} onOpenChange={(next) => !next && onClose()}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>Your ticket</DialogTitle>
          <DialogDescription>{registration?.eventTitle}</DialogDescription>
        </DialogHeader>

        {!ticket && !error ? <PageLoading label="Loading ticket…" /> : null}
        {error ? (
          <Alert variant="destructive">
            <AlertCircleIcon />
            <AlertTitle>{error}</AlertTitle>
          </Alert>
        ) : null}
        {ticket ? (
          <div className="flex flex-col gap-4">
            <Item variant="muted">
              <ItemMedia variant="icon">
                <TicketIcon />
              </ItemMedia>
              <ItemContent>
                <ItemTitle>{registration?.eventTitle}</ItemTitle>
                <ItemDescription>{registration?.attendeeDisplayNameSnapshot}</ItemDescription>
              </ItemContent>
            </Item>
            <Field>
              <FieldLabel htmlFor="ticket-code">Ticket code</FieldLabel>
              <InputGroup>
                <InputGroupInput
                  id="ticket-code"
                  readOnly
                  value={ticket.ticketCode}
                  className="font-mono text-lg tracking-widest"
                />
                <InputGroupAddon align="inline-end">
                  <InputGroupButton onClick={copy} aria-label="Copy ticket code">
                    {copied ? <CheckIcon /> : <CopyIcon />}
                  </InputGroupButton>
                </InputGroupAddon>
              </InputGroup>
              <FieldDescription>
                Issued {formatDateTime(ticket.issuedAt)} · Present this code at check-in.
              </FieldDescription>
            </Field>
          </div>
        ) : null}
      </DialogContent>
    </Dialog>
  );
}
