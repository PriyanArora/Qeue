import { useState } from 'react';
import { toast } from 'sonner';
import { Clock, MapPin, Pencil, Plus, Trash2 } from 'lucide-react';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { FormDialog } from '@/pages/organizer/tabs/FormDialog';
import { Field, FieldDescription, FieldError, FieldGroup, FieldLabel } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { Item, ItemActions, ItemContent, ItemDescription, ItemGroup, ItemTitle } from '@/components/ui/item';
import { NativeSelect, NativeSelectOption } from '@/components/ui/native-select';
import { Textarea } from '@/components/ui/textarea';
import { ToggleGroup, ToggleGroupItem } from '@/components/ui/toggle-group';
import { useQuery } from '@tanstack/react-query';
import { client } from '@/lib/api';
import { eventQueries } from '@/pages/organizer/eventQueries';
import { useSave } from '@/hooks/useSave';
import type { Session, SessionRequest, SessionStatus, Speaker } from '@/lib/types';
import { eventStatusMeta, isKeyOf } from '@/lib/labels';
import { formatDate, formatTime, fromZonedInputValue, toZonedInputValue } from '@/lib/datetime';
import { DEFAULT_CAPACITY, parseWholeNumber } from '@/pages/organizer/tabs/numberField';
import { ConfirmDialog } from '@/components/ConfirmDialog';
import { ResourceSection } from '@/pages/organizer/tabs/ResourceSection';
import { allLoads } from '@/components/QueryState';

const SESSION_STATUSES: SessionStatus[] = ['DRAFT', 'PUBLISHED', 'CANCELLED'];

export function SessionsSection({ eventId, timezone, editable }: { eventId: string; timezone: string; editable: boolean }) {
  const queries = eventQueries(eventId);
  const listQuery = useQuery(queries.sessions);
  const { data } = listQuery;
  const speakersQuery = useQuery(queries.speakers);
  const speakers = speakersQuery.data ?? [];
  const [editing, setEditing] = useState<Session | 'new' | null>(null);
  const [removing, setRemoving] = useState<Session | null>(null);

  const list = data ?? [];

  return (
    <ResourceSection
      title="Sessions"
      description="Build your agenda. Only published sessions show on the public page."
      action={
        editable ? (
          <Button size="sm" onClick={() => setEditing('new')}>
            <Plus data-icon="inline-start" />
            Add session
          </Button>
        ) : null
      }
      query={allLoads([listQuery, speakersQuery])}
      isEmpty={list.length === 0}
      emptyTitle="No sessions yet"
      emptyDescription="Add talks, workshops, and breaks to build your agenda."
      emptyAction={
        editable ? (
          <Button size="sm" onClick={() => setEditing('new')}>
            Add your first session
          </Button>
        ) : null
      }
      dialogs={
        <>
          {editing ? (
            <SessionDialog
              eventId={eventId}
              timezone={timezone}
              existing={editing === 'new' ? null : editing}
              speakers={speakers}
              onClose={() => setEditing(null)}
            />
          ) : null}
          <ConfirmDialog
            target={removing}
            onClose={() => setRemoving(null)}
            action={(session) =>
              client.DELETE('/api/organizer/events/{eventId}/sessions/{sessionId}', {
                params: { path: { eventId, sessionId: session.id } },
              })}
            changes={[queries.sessions.queryKey]}
            success="Session removed."
            fallback="Could not remove session."
            title="Remove session?"
            message={(session) => `"${session.title}" will be permanently removed from the agenda.`}
            confirmLabel="Remove session"
            destructive
          />
        </>
      }
    >
      <ItemGroup className="gap-2">
        {list.map((s) => {
          const status = eventStatusMeta[s.status];
          return (
            <Item role="listitem" key={s.id} variant="outline" className="items-start">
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
  const { busy, run, fields } = useSave(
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
    <FormDialog
      title={existing ? 'Edit session' : 'New session'}
      submitLabel={existing ? 'Save' : 'Add session'}
      busy={busy}
      onSave={() => void save()}
      onClose={onClose}
      className="sm:max-w-lg"
    >
      <FieldGroup>
        <Field>
          <FieldLabel htmlFor="session-title">Title</FieldLabel>
          <Input
            id="session-title"
            aria-invalid={Boolean(fields.title)}
            value={form.title}
            onChange={(e) => setForm({ ...form, title: e.target.value })}
            placeholder="Opening keynote"
            required
          />
          <FieldError>{fields.title}</FieldError>
        </Field>
        <Field>
          <FieldLabel htmlFor="session-description">Description</FieldLabel>
          <Textarea
            id="session-description"
            aria-invalid={Boolean(fields.description)}
            rows={2}
            value={form.description}
            onChange={(e) => setForm({ ...form, description: e.target.value })}
          />
          <FieldError>{fields.description}</FieldError>
        </Field>
        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
          <Field>
            <FieldLabel htmlFor="session-starts">Starts at</FieldLabel>
            <Input
              id="session-starts"
              aria-invalid={Boolean(fields.startsAt)}
              type="datetime-local"
              value={form.startsAt}
              onChange={(e) => setForm({ ...form, startsAt: e.target.value })}
              required
            />
            <FieldError>{fields.startsAt}</FieldError>
          </Field>
          <Field>
            <FieldLabel htmlFor="session-ends">Ends at</FieldLabel>
            <Input
              id="session-ends"
              aria-invalid={Boolean(fields.endsAt)}
              type="datetime-local"
              value={form.endsAt}
              onChange={(e) => setForm({ ...form, endsAt: e.target.value })}
              required
            />
            <FieldError>{fields.endsAt}</FieldError>
          </Field>
          <Field>
            <FieldLabel htmlFor="session-room">Room</FieldLabel>
            <Input
              id="session-room"
              aria-invalid={Boolean(fields.roomName)}
              value={form.roomName}
              onChange={(e) => setForm({ ...form, roomName: e.target.value })}
              placeholder="Main Hall"
            />
            <FieldError>{fields.roomName}</FieldError>
          </Field>
          <Field>
            <FieldLabel htmlFor="session-capacity">Capacity</FieldLabel>
            <Input
              id="session-capacity"
              aria-invalid={Boolean(fields.capacity)}
              type="number"
              min={1}
              value={form.capacity}
              onChange={(e) => setForm({ ...form, capacity: e.target.value })}
            />
            <FieldError>{fields.capacity}</FieldError>
          </Field>
        </div>
        <Field>
          <FieldLabel htmlFor="session-status">Status</FieldLabel>
          <NativeSelect
            id="session-status"
            aria-invalid={Boolean(fields.status)}
            value={form.status}
            onChange={(e) => isKeyOf(eventStatusMeta, e.target.value) && setForm({ ...form, status: e.target.value })}
          >
            {SESSION_STATUSES.map((s) => (
              <NativeSelectOption key={s} value={s}>
                {eventStatusMeta[s].label}
              </NativeSelectOption>
            ))}
          </NativeSelect>
          <FieldError>{fields.status}</FieldError>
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
    </FormDialog>
  );
}
