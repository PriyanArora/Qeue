import { useState } from 'react';
import { toast } from 'sonner';
import { Clock, MapPin, Pencil, Plus, Trash2 } from 'lucide-react';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Dialog, DialogContent, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog';
import { Field, FieldDescription, FieldGroup, FieldLabel } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { Item, ItemActions, ItemContent, ItemDescription, ItemGroup, ItemTitle } from '@/components/ui/item';
import { NativeSelect, NativeSelectOption } from '@/components/ui/native-select';
import { Spinner } from '@/components/ui/spinner';
import { Textarea } from '@/components/ui/textarea';
import { ToggleGroup, ToggleGroupItem } from '@/components/ui/toggle-group';
import { useQuery } from '@tanstack/react-query';
import { client } from '@/lib/api';
import { eventQueries } from '@/pages/organizer/eventQueries';
import { useSave } from '@/pages/organizer/tabs/useSave';
import type { Session, SessionRequest, SessionStatus, Speaker } from '@/lib/types';
import { eventStatusMeta, isKeyOf } from '@/lib/labels';
import { formatDate, formatTime, fromZonedInputValue, toZonedInputValue } from '@/lib/datetime';
import { DEFAULT_CAPACITY, parseWholeNumber } from '@/pages/organizer/tabs/numberField';
import { ConfirmDialog } from '@/components/ConfirmDialog';
import { ResourceSection } from '@/pages/organizer/tabs/ResourceSection';

const SESSION_STATUSES: SessionStatus[] = ['DRAFT', 'PUBLISHED', 'CANCELLED'];

export function SessionsSection({ eventId, timezone, editable }: { eventId: string; timezone: string; editable: boolean }) {
  const queries = eventQueries(eventId);
  const { data, isPending, error, refetch } = useQuery(queries.sessions);
  const { data: speakers = [] } = useQuery(queries.speakers);
  const [editing, setEditing] = useState<Session | null>(null);
  const [creating, setCreating] = useState(false);
  const [removing, setRemoving] = useState<Session | null>(null);

  const list = (data ?? []).slice().sort((a, b) => +new Date(a.startsAt) - +new Date(b.startsAt));

  const removal = useSave(
    (session: Session) =>
      client.DELETE('/api/organizer/events/{eventId}/sessions/{sessionId}', {
        params: { path: { eventId, sessionId: session.id } },
      }),
    [queries.sessions.queryKey],
    'Session removed.',
    'Could not remove session.',
  );

  const remove = async () => {
    if (removing) {
      await removal.run(removing);
    }
  };

  return (
    <ResourceSection
      title="Sessions"
      description="Build your agenda. Only published sessions show on the public page."
      action={
        editable ? (
          <Button size="sm" onClick={() => setCreating(true)}>
            <Plus data-icon="inline-start" />
            Add session
          </Button>
        ) : null
      }
      loading={isPending}
      error={error}
      onRetry={() => void refetch()}
      isEmpty={list.length === 0}
      emptyTitle="No sessions yet"
      emptyDescription="Add talks, workshops, and breaks to build your agenda."
      emptyAction={
        editable ? (
          <Button size="sm" onClick={() => setCreating(true)}>
            Add your first session
          </Button>
        ) : null
      }
    >
      <ItemGroup className="gap-2">
        {list.map((s) => {
          const status = eventStatusMeta[s.status];
          return (
            <Item key={s.id} variant="outline" className="items-start">
              <ItemContent>
                <ItemTitle>
                  {s.title}
                  <Badge variant={status.variant}>{status.label}</Badge>
                </ItemTitle>
                <ItemDescription className="flex flex-wrap items-center gap-x-4 gap-y-1">
                  <span className="inline-flex items-center gap-1.5">
                    <Clock className="size-3.5" />
                    {formatDate(s.startsAt, timezone)} · {formatTime(s.startsAt, timezone)}–{formatTime(s.endsAt, timezone)}
                  </span>
                  {s.roomName ? (
                    <span className="inline-flex items-center gap-1.5">
                      <MapPin className="size-3.5" />
                      {s.roomName}
                    </span>
                  ) : null}
                  <span>Cap. {s.capacity}</span>
                </ItemDescription>
                {s.speakers && s.speakers.length > 0 ? (
                  <ItemDescription>Speakers: {s.speakers.map((sp) => sp.name).join(', ')}</ItemDescription>
                ) : null}
              </ItemContent>
              {editable ? (
                <ItemActions>
                  <Button variant="ghost" size="icon-sm" aria-label={`Edit ${s.title}`} onClick={() => setEditing(s)}>
                    <Pencil />
                  </Button>
                  <Button variant="ghost" size="icon-sm" aria-label={`Remove ${s.title}`} onClick={() => setRemoving(s)}>
                    <Trash2 />
                  </Button>
                </ItemActions>
              ) : null}
            </Item>
          );
        })}
      </ItemGroup>

      {creating || editing ? (
        <SessionDialog
          eventId={eventId}
          timezone={timezone}
          existing={editing}
          speakers={speakers}
          onClose={() => {
            setCreating(false);
            setEditing(null);
          }}
        />
      ) : null}
      <ConfirmDialog
        open={!!removing}
        onClose={() => setRemoving(null)}
        onConfirm={remove}
        title="Remove session?"
        message={`"${removing?.title}" will be permanently removed from the agenda.`}
        confirmLabel="Remove session"
        destructive
      />
    </ResourceSection>
  );
}

function SessionDialog({
  eventId,
  timezone,
  existing,
  speakers,
  onClose,
}: {
  eventId: string;
  timezone: string;
  existing: Session | null;
  speakers: Speaker[];
  onClose: () => void;
}) {
  const [form, setForm] = useState({
    title: existing?.title ?? '',
    description: existing?.description ?? '',
    startsAt: toZonedInputValue(existing?.startsAt, timezone),
    endsAt: toZonedInputValue(existing?.endsAt, timezone),
    roomName: existing?.roomName ?? '',
    capacity: String(existing?.capacity ?? DEFAULT_CAPACITY),
    status: existing?.status ?? 'DRAFT',
    speakerIds: existing?.speakers?.map((s) => s.id) ?? [],
  });
  const { busy, run } = useSave(
    () => {
      const payload: SessionRequest = {
        title: form.title.trim(),
        description: form.description.trim(),
        startsAt: fromZonedInputValue(form.startsAt, timezone),
        endsAt: fromZonedInputValue(form.endsAt, timezone),
        roomName: form.roomName.trim(),
        capacity: Number(form.capacity),
        status: form.status,
        speakerIds: form.speakerIds,
      };
      return existing
        ? client.PUT('/api/organizer/events/{eventId}/sessions/{sessionId}', {
          params: { path: { eventId, sessionId: existing.id } },
          body: payload,
        })
        : client.POST('/api/organizer/events/{eventId}/sessions', { params: { path: { eventId } }, body: payload });
    },
    [eventQueries(eventId).sessions.queryKey],
    existing ? 'Session updated.' : 'Session added.',
    'Could not save session.',
  );

  const save = async () => {
    if (!form.title.trim()) {
      return toast.error('Title is required.');
    }

    if (!form.startsAt || !form.endsAt) {
      return toast.error('Start and end times are required.');
    }

    if (new Date(form.endsAt) <= new Date(form.startsAt)) {
      return toast.error('End must be after start.');
    }

    if (parseWholeNumber(form.capacity, 1) === null) {
      return toast.error('Capacity must be a whole number, 1 or more.');
    }

    if (await run()) {
      onClose();
    }
  };

  return (
    <Dialog open onOpenChange={(open) => {
      if (!open) {
        onClose();
      }
    }}>
      <DialogContent className="sm:max-w-lg">
        <DialogHeader>
          <DialogTitle>{existing ? 'Edit session' : 'New session'}</DialogTitle>
        </DialogHeader>
        <FieldGroup>
          <Field>
            <FieldLabel htmlFor="session-title">Title</FieldLabel>
            <Input
              id="session-title"
              value={form.title}
              onChange={(e) => setForm({ ...form, title: e.target.value })}
              placeholder="Opening keynote"
              required
            />
          </Field>
          <Field>
            <FieldLabel htmlFor="session-description">Description</FieldLabel>
            <Textarea
              id="session-description"
              rows={2}
              value={form.description}
              onChange={(e) => setForm({ ...form, description: e.target.value })}
            />
          </Field>
          <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
            <Field>
              <FieldLabel htmlFor="session-starts">Starts at</FieldLabel>
              <Input
                id="session-starts"
                type="datetime-local"
                value={form.startsAt}
                onChange={(e) => setForm({ ...form, startsAt: e.target.value })}
                required
              />
            </Field>
            <Field>
              <FieldLabel htmlFor="session-ends">Ends at</FieldLabel>
              <Input
                id="session-ends"
                type="datetime-local"
                value={form.endsAt}
                onChange={(e) => setForm({ ...form, endsAt: e.target.value })}
                required
              />
            </Field>
            <Field>
              <FieldLabel htmlFor="session-room">Room</FieldLabel>
              <Input
                id="session-room"
                value={form.roomName}
                onChange={(e) => setForm({ ...form, roomName: e.target.value })}
                placeholder="Main Hall"
              />
            </Field>
            <Field>
              <FieldLabel htmlFor="session-capacity">Capacity</FieldLabel>
              <Input
                id="session-capacity"
                type="number"
                min={1}
                value={form.capacity}
                onChange={(e) => setForm({ ...form, capacity: e.target.value })}
              />
            </Field>
          </div>
          <Field>
            <FieldLabel htmlFor="session-status">Status</FieldLabel>
            <NativeSelect
              id="session-status"
              value={form.status}
              onChange={(e) => isKeyOf(eventStatusMeta, e.target.value) && setForm({ ...form, status: e.target.value })}
            >
              {SESSION_STATUSES.map((s) => (
                <NativeSelectOption key={s} value={s}>
                  {eventStatusMeta[s].label}
                </NativeSelectOption>
              ))}
            </NativeSelect>
          </Field>
          <Field>
            <FieldLabel id="session-speakers-label">Speakers</FieldLabel>
            {speakers.length > 0 ? (
              <ToggleGroup
                aria-labelledby="session-speakers-label"
                multiple
                variant="outline"
                size="sm"
                className="flex-wrap"
                value={form.speakerIds}
                onValueChange={(speakerIds: string[]) => setForm({ ...form, speakerIds })}
              >
                {speakers.map((sp) => (
                  <ToggleGroupItem key={sp.id} value={sp.id}>
                    {sp.name}
                  </ToggleGroupItem>
                ))}
              </ToggleGroup>
            ) : (
              <FieldDescription>Add speakers first to assign them here.</FieldDescription>
            )}
          </Field>
        </FieldGroup>
        <DialogFooter>
          <Button variant="ghost" onClick={onClose} disabled={busy}>
            Cancel
          </Button>
          <Button onClick={() => void save()} disabled={busy}>
            {busy ? <Spinner data-icon="inline-start" aria-hidden /> : null}
            {existing ? 'Save' : 'Add session'}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
