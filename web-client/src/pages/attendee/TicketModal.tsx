import { useState } from 'react';
import { AlertCircleIcon, CheckIcon, CopyIcon, TicketIcon } from 'lucide-react';
import { toast } from 'sonner';
import { api, errorMessage } from '@/lib/api';
import type { Registration } from '@/lib/types';
import { formatDateTime } from '@/lib/datetime';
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

/** Shows the ticket code of a confirmed registration, the same code on every view. */
export function TicketModal({
  registration,
  open,
  onClose,
}: {
  registration: Registration | null;
  open: boolean;
  onClose: () => void;
}) {
  return (
    <Dialog open={open} onOpenChange={(next) => {
      if (!next) {
        onClose();
      }
    }}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>Your ticket</DialogTitle>
          <DialogDescription>{registration?.eventTitle}</DialogDescription>
        </DialogHeader>
        {registration ? <TicketBody registration={registration} /> : null}
      </DialogContent>
    </Dialog>
  );
}

function TicketBody({ registration }: { registration: Registration }) {
  const { data: ticket, error } = api.useQuery('get', '/api/me/registrations/{registrationId}/ticket', {
    params: { path: { registrationId: registration.registrationId } },
  });
  const [copied, setCopied] = useState(false);

  const copy = () => {
    if (!ticket) {
      return;
    }

    const showCopied = () => {
      setCopied(true);
      setTimeout(() => setCopied(false), 1800);
    };

    navigator.clipboard.writeText(ticket.ticketCode).then(showCopied, () => toast.error('Could not copy. Select the code instead.'));
  };

  return (
    <>
      {!ticket && !error ? <PageLoading label="Loading ticket…" /> : null}
      {error ? (
        <Alert variant="destructive">
          <AlertCircleIcon />
          <AlertTitle>{errorMessage(error, 'Something went wrong.')}</AlertTitle>
        </Alert>
      ) : null}
      {ticket ? (
        <div className="flex flex-col gap-4">
          <Item variant="muted">
            <ItemMedia variant="icon">
              <TicketIcon />
            </ItemMedia>
            <ItemContent>
              <ItemTitle>{registration.eventTitle}</ItemTitle>
              <ItemDescription>{registration.attendeeDisplayNameSnapshot}</ItemDescription>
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
            <span role="status" className="sr-only">{copied ? 'Ticket code copied' : ''}</span>
            <FieldDescription>
              Issued {formatDateTime(ticket.issuedAt)} · Present this code at check-in.
            </FieldDescription>
          </Field>
        </div>
      ) : null}
    </>
  );
}
