import { useState } from 'react';
import { toast } from 'sonner';
import { Clock, MapPin, Pencil, Plus, Trash2 } from 'lucide-react';
import { Avatar, AvatarFallback, AvatarImage } from '@/components/ui/avatar';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import {
  Dialog,
  DialogContent,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from '@/components/ui/dialog';
import { Field, FieldDescription, FieldGroup, FieldLabel } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import {
  Item,
  ItemActions,
  ItemContent,
  ItemDescription,
  ItemGroup,
  ItemMedia,
  ItemTitle,
} from '@/components/ui/item';
import { NativeSelect, NativeSelectOption } from '@/components/ui/native-select';
import { Spinner } from '@/components/ui/spinner';
import { Textarea } from '@/components/ui/textarea';
import { ToggleGroup, ToggleGroupItem } from '@/components/ui/toggle-group';
import { organizerApi, ApiError } from '../../../lib/api';
import { useApi } from '../../../hooks/useApi';
import type { EventStatus, Session, SessionRequest, Speaker, SpeakerRequest } from '../../../lib/types';
import {
  eventStatusMeta,
  formatDate,
  formatTime,
  fromZonedInputValue,
  initials,
  isKeyOf,
  toZonedInputValue,
} from '../../../lib/format';
import { useEventContext } from '../EventManageLayout';
import { ConfirmDialog } from '../../../components/organizer/ConfirmDialog';
import { ResourceSection } from '../../../components/organizer/ResourceSection';

const SESSION_STATUSES: EventStatus[] = ['DRAFT', 'PUBLISHED', 'CANCELLED'];

export function AgendaTab() {
  const { event } = useEventContext();
  const speakersState = useApi((s) => organizerApi.speakers(event.id, s), [event.id]);
  const sessionsState = useApi((s) => organizerApi.sessions(event.id, s), [event.id]);

  return (
    <div className="flex flex-col gap-12">
      <SpeakersSection eventId={event.id} state={speakersState} onChange={() => sessionsState.reload()} />
      <SessionsSection
        eventId={event.id}
        timezone={event.timezone}
        state={sessionsState}
        speakers={speakersState.data ?? []}
      />
    </div>
  );
}

/* ------------------------------------------------------------------ speakers */
function SpeakersSection({
  eventId,
  state,
  onChange,
}: {
  eventId: string;
  state: ReturnType<typeof useApi<Speaker[]>>;
  onChange: () => void;
}) {
  const { data, loading, error, reload } = state;
  const [editing, setEditing] = useState<Speaker | null>(null);
  const [creating, setCreating] = useState(false);
  const [removing, setRemoving] = useState<Speaker | null>(null);

  const remove = async () => {
    if (!removing) return;
    try {
      await organizerApi.deleteSpeaker(eventId, removing.id);
      toast.success('Speaker removed.');
      reload();
      onChange();
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : 'Could not remove speaker.');
    }
  };

  return (
    <ResourceSection
      title="Speakers"
      description="Add the people presenting at your event, then assign them to sessions."
      action={
        <Button size="sm" onClick={() => setCreating(true)}>
          <Plus />
          Add speaker
        </Button>
      }
      loading={loading}
      error={error}
      onRetry={reload}
      isEmpty={(data ?? []).length === 0}
      emptyTitle="No speakers yet"
      emptyDescription="Add speakers to feature them on the public event page."
      emptyAction={
        <Button size="sm" onClick={() => setCreating(true)}>
          Add your first speaker
        </Button>
      }
    >
      <ItemGroup className="grid grid-cols-1 gap-2 sm:grid-cols-2">
        {(data ?? []).map((sp) => (
          <Item key={sp.id} variant="outline" className="items-start">
            <ItemMedia>
              <Avatar size="lg">
                {sp.photoUrl ? <AvatarImage src={sp.photoUrl} alt="" /> : null}
                <AvatarFallback>{initials(sp.name)}</AvatarFallback>
              </Avatar>
            </ItemMedia>
            <ItemContent>
              <ItemTitle>{sp.name}</ItemTitle>
              <ItemDescription>{[sp.title, sp.organization].filter(Boolean).join(' · ')}</ItemDescription>
              {sp.bio ? <ItemDescription className="line-clamp-2">{sp.bio}</ItemDescription> : null}
            </ItemContent>
            <ItemActions>
              <Button variant="ghost" size="icon-sm" aria-label={`Edit ${sp.name}`} onClick={() => setEditing(sp)}>
                <Pencil />
              </Button>
              <Button variant="ghost" size="icon-sm" aria-label={`Remove ${sp.name}`} onClick={() => setRemoving(sp)}>
                <Trash2 />
              </Button>
            </ItemActions>
          </Item>
        ))}
      </ItemGroup>

      {creating || editing ? (
        <SpeakerDialog
          eventId={eventId}
          existing={editing}
          onClose={() => {
            setCreating(false);
            setEditing(null);
          }}
          onSaved={() => {
            reload();
            onChange();
          }}
        />
      ) : null}
      <ConfirmDialog
        open={!!removing}
        onClose={() => setRemoving(null)}
        onConfirm={remove}
        title="Remove speaker?"
        message={`${removing?.name} will be removed and unassigned from any sessions.`}
        confirmLabel="Remove speaker"
        destructive
      />
    </ResourceSection>
  );
}

function SpeakerDialog({
  eventId,
  existing,
  onClose,
  onSaved,
}: {
  eventId: string;
  existing: Speaker | null;
  onClose: () => void;
  onSaved: () => void;
}) {
  const [form, setForm] = useState<SpeakerRequest>({
    name: existing?.name ?? '',
    title: existing?.title ?? '',
    organization: existing?.organization ?? '',
    bio: existing?.bio ?? '',
    photoUrl: existing?.photoUrl ?? '',
  });
  const [busy, setBusy] = useState(false);

  const save = async () => {
    if (!form.name.trim()) {
      toast.error('Name is required.');
      return;
    }
    setBusy(true);
    try {
      const payload = { ...form, photoUrl: form.photoUrl?.trim() || undefined };
      if (existing) await organizerApi.updateSpeaker(eventId, existing.id, payload);
      else await organizerApi.createSpeaker(eventId, payload);
      toast.success(existing ? 'Speaker updated.' : 'Speaker added.');
      onSaved();
      onClose();
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : 'Could not save speaker.');
    } finally {
      setBusy(false);
    }
  };

  return (
    <Dialog open onOpenChange={(open) => !open && onClose()}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>{existing ? 'Edit speaker' : 'New speaker'}</DialogTitle>
        </DialogHeader>
        <FieldGroup>
          <Field>
            <FieldLabel htmlFor="speaker-name">Name</FieldLabel>
            <Input
              id="speaker-name"
              value={form.name}
              onChange={(e) => setForm({ ...form, name: e.target.value })}
              placeholder="Ada Lovelace"
              required
            />
          </Field>
          <div className="grid grid-cols-2 gap-4">
            <Field>
              <FieldLabel htmlFor="speaker-title">Title</FieldLabel>
              <Input
                id="speaker-title"
                value={form.title}
                onChange={(e) => setForm({ ...form, title: e.target.value })}
                placeholder="Principal Engineer"
              />
            </Field>
            <Field>
              <FieldLabel htmlFor="speaker-org">Organization</FieldLabel>
              <Input
                id="speaker-org"
                value={form.organization}
                onChange={(e) => setForm({ ...form, organization: e.target.value })}
                placeholder="Qeue"
              />
            </Field>
          </div>
          <Field>
            <FieldLabel htmlFor="speaker-photo">Photo URL</FieldLabel>
            <Input
              id="speaker-photo"
              value={form.photoUrl ?? ''}
              onChange={(e) => setForm({ ...form, photoUrl: e.target.value })}
              placeholder="https://…"
            />
            <FieldDescription>Optional. Initials are shown if blank.</FieldDescription>
          </Field>
          <Field>
            <FieldLabel htmlFor="speaker-bio">Bio</FieldLabel>
            <Textarea
              id="speaker-bio"
              rows={3}
              value={form.bio}
              onChange={(e) => setForm({ ...form, bio: e.target.value })}
              placeholder="A short bio…"
            />
          </Field>
        </FieldGroup>
        <DialogFooter>
          <Button variant="ghost" onClick={onClose} disabled={busy}>
            Cancel
          </Button>
          <Button onClick={save} disabled={busy}>
            {busy ? <Spinner aria-hidden /> : null}
            {existing ? 'Save' : 'Add speaker'}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}

/* ------------------------------------------------------------------ sessions */
function SessionsSection({
  eventId,
  timezone,
  state,
  speakers,
}: {
  eventId: string;
  timezone: string;
  state: ReturnType<typeof useApi<Session[]>>;
  speakers: Speaker[];
}) {
  const { data, loading, error, reload } = state;
  const [editing, setEditing] = useState<Session | null>(null);
  const [creating, setCreating] = useState(false);
  const [removing, setRemoving] = useState<Session | null>(null);

  const list = (data ?? []).slice().sort((a, b) => +new Date(a.startsAt) - +new Date(b.startsAt));

  const remove = async () => {
    if (!removing) return;
    try {
      await organizerApi.deleteSession(eventId, removing.id);
      toast.success('Session removed.');
      reload();
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : 'Could not remove session.');
    }
  };

  return (
    <ResourceSection
      title="Sessions"
      description="Build your agenda. Only published sessions show on the public page."
      action={
        <Button size="sm" onClick={() => setCreating(true)}>
          <Plus />
          Add session
        </Button>
      }
      loading={loading}
      error={error}
      onRetry={reload}
      isEmpty={list.length === 0}
      emptyTitle="No sessions yet"
      emptyDescription="Add talks, workshops, and breaks to build your agenda."
      emptyAction={
        <Button size="sm" onClick={() => setCreating(true)}>
          Add your first session
        </Button>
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
              <ItemActions>
                <Button variant="ghost" size="icon-sm" aria-label={`Edit ${s.title}`} onClick={() => setEditing(s)}>
                  <Pencil />
                </Button>
                <Button variant="ghost" size="icon-sm" aria-label={`Remove ${s.title}`} onClick={() => setRemoving(s)}>
                  <Trash2 />
                </Button>
              </ItemActions>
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
          onSaved={reload}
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
  onSaved,
}: {
  eventId: string;
  timezone: string;
  existing: Session | null;
  speakers: Speaker[];
  onClose: () => void;
  onSaved: () => void;
}) {
  const [form, setForm] = useState({
    title: existing?.title ?? '',
    description: existing?.description ?? '',
    startsAt: toZonedInputValue(existing?.startsAt, timezone),
    endsAt: toZonedInputValue(existing?.endsAt, timezone),
    roomName: existing?.roomName ?? '',
    capacity: existing?.capacity ?? 50,
    status: existing?.status ?? 'DRAFT',
    speakerIds: existing?.speakers?.map((s) => s.id) ?? [],
  });
  const [busy, setBusy] = useState(false);

  const save = async () => {
    if (!form.title.trim()) return toast.error('Title is required.');
    if (!form.startsAt || !form.endsAt) return toast.error('Start and end times are required.');
    if (new Date(form.endsAt) <= new Date(form.startsAt)) return toast.error('End must be after start.');
    setBusy(true);
    try {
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
      if (existing) await organizerApi.updateSession(eventId, existing.id, payload);
      else await organizerApi.createSession(eventId, payload);
      toast.success(existing ? 'Session updated.' : 'Session added.');
      onSaved();
      onClose();
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : 'Could not save session.');
    } finally {
      setBusy(false);
    }
  };

  return (
    <Dialog open onOpenChange={(open) => !open && onClose()}>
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
                onChange={(e) => setForm({ ...form, capacity: Number(e.target.value) })}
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
          <Button onClick={save} disabled={busy}>
            {busy ? <Spinner aria-hidden /> : null}
            {existing ? 'Save' : 'Add session'}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
