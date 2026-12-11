import { useState } from 'react';
import { toast } from 'sonner';
import { Pencil, Plus, Trash2 } from 'lucide-react';
import { SpeakerAvatar } from '@/components/SpeakerAvatar';
import { Button } from '@/components/ui/button';
import { FormDialog } from '@/pages/organizer/tabs/FormDialog';
import { Field, FieldDescription, FieldError, FieldGroup, FieldLabel } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { Item, ItemActions, ItemContent, ItemDescription, ItemGroup, ItemMedia, ItemTitle } from '@/components/ui/item';
import { Textarea } from '@/components/ui/textarea';
import { useQuery } from '@tanstack/react-query';
import { client } from '@/lib/api';
import { eventQueries } from '@/pages/organizer/eventQueries';
import { useSave } from '@/hooks/useSave';
import type { Speaker, SpeakerRequest } from '@/lib/types';
import { ConfirmDialog } from '@/components/ConfirmDialog';
import { ResourceSection } from '@/pages/organizer/tabs/ResourceSection';

/** Speaker changes also refresh the sessions, which list their speakers. */
function speakerChanges(eventId: string) {
  const queries = eventQueries(eventId);
  return [queries.speakers.queryKey, queries.sessions.queryKey];
}

export function SpeakersSection({ eventId, editable }: { eventId: string; editable: boolean }) {
  const listQuery = useQuery(eventQueries(eventId).speakers);
  const { data } = listQuery;
  const [editing, setEditing] = useState<Speaker | 'new' | null>(null);
  const [removing, setRemoving] = useState<Speaker | null>(null);

  return (
    <ResourceSection
      title="Speakers"
      description="Add the people presenting at your event, then assign them to sessions."
      action={
        editable ? (
          <Button size="sm" onClick={() => setEditing('new')}>
            <Plus data-icon="inline-start" />
            Add speaker
          </Button>
        ) : null
      }
      query={listQuery}
      isEmpty={(data ?? []).length === 0}
      emptyTitle="No speakers yet"
      emptyDescription="Add speakers to feature them on the public event page."
      emptyAction={
        editable ? (
          <Button size="sm" onClick={() => setEditing('new')}>
            Add your first speaker
          </Button>
        ) : null
      }
      dialogs={
        <>
          {editing ? (
            <SpeakerDialog
              eventId={eventId}
              existing={editing === 'new' ? null : editing}
              onClose={() => setEditing(null)}
            />
          ) : null}
          <ConfirmDialog
            target={removing}
            onClose={() => setRemoving(null)}
            action={(speaker) =>
              client.DELETE('/api/organizer/events/{eventId}/speakers/{speakerId}', {
                params: { path: { eventId, speakerId: speaker.id } },
              })}
            changes={speakerChanges(eventId)}
            success="Speaker removed."
            fallback="Could not remove speaker."
            title="Remove speaker?"
            message={(speaker) => `${speaker.name} will be removed and unassigned from any sessions.`}
            confirmLabel="Remove speaker"
            destructive
          />
        </>
      }
    >
      <ItemGroup className="grid grid-cols-1 gap-2 sm:grid-cols-2">
        {(data ?? []).map((sp) => (
          <Item role="listitem" key={sp.id} variant="outline" className="items-start">
            <ItemMedia>
              <SpeakerAvatar speaker={sp} />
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
  const { busy, run, fields } = useSave(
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
    <FormDialog
      title={existing ? 'Edit speaker' : 'New speaker'}
      submitLabel={existing ? 'Save' : 'Add speaker'}
      busy={busy}
      onSave={() => void save()}
      onClose={onClose}
    >
      <FieldGroup>
        <Field>
          <FieldLabel htmlFor="speaker-name">Name</FieldLabel>
          <Input
            id="speaker-name"
            aria-invalid={Boolean(fields.name)}
            value={form.name}
            onChange={(e) => setForm({ ...form, name: e.target.value })}
            placeholder="Ada Lovelace"
            required
          />
          <FieldError>{fields.name}</FieldError>
        </Field>
        <div className="grid grid-cols-2 gap-4">
          <Field>
            <FieldLabel htmlFor="speaker-title">Title</FieldLabel>
            <Input
              id="speaker-title"
              aria-invalid={Boolean(fields.title)}
              value={form.title}
              onChange={(e) => setForm({ ...form, title: e.target.value })}
              placeholder="Principal Engineer"
            />
            <FieldError>{fields.title}</FieldError>
          </Field>
          <Field>
            <FieldLabel htmlFor="speaker-org">Organization</FieldLabel>
            <Input
              id="speaker-org"
              aria-invalid={Boolean(fields.organization)}
              value={form.organization}
              onChange={(e) => setForm({ ...form, organization: e.target.value })}
              placeholder="qeue"
            />
            <FieldError>{fields.organization}</FieldError>
          </Field>
        </div>
        <Field>
          <FieldLabel htmlFor="speaker-photo">Photo URL</FieldLabel>
          <Input
            id="speaker-photo"
            aria-invalid={Boolean(fields.photoUrl)}
            value={form.photoUrl ?? ''}
            onChange={(e) => setForm({ ...form, photoUrl: e.target.value })}
            placeholder="https://…"
          />
          <FieldDescription>Optional. Initials are shown if blank.</FieldDescription>
          <FieldError>{fields.photoUrl}</FieldError>
        </Field>
        <Field>
          <FieldLabel htmlFor="speaker-bio">Bio</FieldLabel>
          <Textarea
            id="speaker-bio"
            aria-invalid={Boolean(fields.bio)}
            rows={3}
            value={form.bio}
            onChange={(e) => setForm({ ...form, bio: e.target.value })}
            placeholder="A short bio…"
          />
          <FieldError>{fields.bio}</FieldError>
        </Field>
      </FieldGroup>
    </FormDialog>
  );
}
