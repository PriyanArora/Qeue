import { useState } from 'react';
import { toast } from 'sonner';
import { Pencil, Plus, Trash2 } from 'lucide-react';
import { Avatar, AvatarFallback, AvatarImage } from '@/components/ui/avatar';
import { Button } from '@/components/ui/button';
import { Dialog, DialogContent, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog';
import { Field, FieldDescription, FieldGroup, FieldLabel } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { Item, ItemActions, ItemContent, ItemDescription, ItemGroup, ItemMedia, ItemTitle } from '@/components/ui/item';
import { Spinner } from '@/components/ui/spinner';
import { Textarea } from '@/components/ui/textarea';
import { useQuery } from '@tanstack/react-query';
import { client } from '@/lib/api';
import { eventQueries } from '@/pages/organizer/eventQueries';
import { useSave } from '@/pages/organizer/tabs/useSave';
import type { Speaker, SpeakerRequest } from '@/lib/types';
import { initials } from '@/lib/labels';
import { ConfirmDialog } from '@/components/ConfirmDialog';
import { ResourceSection } from '@/pages/organizer/tabs/ResourceSection';

/** Speaker changes also refresh the sessions, which list their speakers. */
function speakerChanges(eventId: string) {
  const queries = eventQueries(eventId);
  return [queries.speakers.queryKey, queries.sessions.queryKey];
}

export function SpeakersSection({ eventId, editable }: { eventId: string; editable: boolean }) {
  const { data, isPending, error, refetch } = useQuery(eventQueries(eventId).speakers);
  const [editing, setEditing] = useState<Speaker | null>(null);
  const [creating, setCreating] = useState(false);
  const [removing, setRemoving] = useState<Speaker | null>(null);

  const removal = useSave(
    (speaker: Speaker) =>
      client.DELETE('/api/organizer/events/{eventId}/speakers/{speakerId}', {
        params: { path: { eventId, speakerId: speaker.id } },
      }),
    speakerChanges(eventId),
    'Speaker removed.',
    'Could not remove speaker.',
  );

  const remove = async () => {
    if (removing) {
      await removal.run(removing);
    }
  };

  return (
    <ResourceSection
      title="Speakers"
      description="Add the people presenting at your event, then assign them to sessions."
      action={
        editable ? (
          <Button size="sm" onClick={() => setCreating(true)}>
            <Plus data-icon="inline-start" />
            Add speaker
          </Button>
        ) : null
      }
      loading={isPending}
      error={error}
      onRetry={() => void refetch()}
      isEmpty={(data ?? []).length === 0}
      emptyTitle="No speakers yet"
      emptyDescription="Add speakers to feature them on the public event page."
      emptyAction={
        editable ? (
          <Button size="sm" onClick={() => setCreating(true)}>
            Add your first speaker
          </Button>
        ) : null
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
            {editable ? (
              <ItemActions>
                <Button variant="ghost" size="icon-sm" aria-label={`Edit ${sp.name}`} onClick={() => setEditing(sp)}>
                  <Pencil />
                </Button>
                <Button variant="ghost" size="icon-sm" aria-label={`Remove ${sp.name}`} onClick={() => setRemoving(sp)}>
                  <Trash2 />
                </Button>
              </ItemActions>
            ) : null}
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
}: {
  eventId: string;
  existing: Speaker | null;
  onClose: () => void;
}) {
  const [form, setForm] = useState<SpeakerRequest>({
    name: existing?.name ?? '',
    title: existing?.title ?? '',
    organization: existing?.organization ?? '',
    bio: existing?.bio ?? '',
    photoUrl: existing?.photoUrl ?? '',
  });
  const { busy, run } = useSave(
    () => {
      const payload = { ...form, photoUrl: form.photoUrl?.trim() || undefined };
      return existing
        ? client.PUT('/api/organizer/events/{eventId}/speakers/{speakerId}', {
          params: { path: { eventId, speakerId: existing.id } },
          body: payload,
        })
        : client.POST('/api/organizer/events/{eventId}/speakers', { params: { path: { eventId } }, body: payload });
    },
    speakerChanges(eventId),
    existing ? 'Speaker updated.' : 'Speaker added.',
    'Could not save speaker.',
  );

  const save = async () => {
    if (!form.name.trim()) {
      return toast.error('Name is required.');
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
                placeholder="qeue"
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
          <Button onClick={() => void save()} disabled={busy}>
            {busy ? <Spinner data-icon="inline-start" aria-hidden /> : null}
            {existing ? 'Save' : 'Add speaker'}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
