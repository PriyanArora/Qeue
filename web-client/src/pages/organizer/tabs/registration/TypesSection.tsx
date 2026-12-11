import { useState } from 'react';
import { toast } from 'sonner';
import { Pencil, Plus, Trash2 } from 'lucide-react';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Dialog, DialogContent, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog';
import { Field, FieldGroup, FieldLabel } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { Item, ItemActions, ItemContent, ItemDescription, ItemGroup, ItemTitle } from '@/components/ui/item';
import { Spinner } from '@/components/ui/spinner';
import { Switch } from '@/components/ui/switch';
import { Textarea } from '@/components/ui/textarea';
import { useQuery } from '@tanstack/react-query';
import { client } from '@/lib/api';
import { eventQueries } from '@/pages/organizer/eventQueries';
import { useSave } from '@/pages/organizer/tabs/useSave';
import type { RegistrationType, RegistrationTypeRequest } from '@/lib/types';
import { DEFAULT_CAPACITY, parseWholeNumber } from '@/pages/organizer/tabs/numberField';
import { useEventContext } from '@/pages/organizer/eventContext';
import { eventPermissions } from '@/lib/eventPermissions';
import { ConfirmDialog } from '@/components/ConfirmDialog';
import { ResourceSection } from '@/pages/organizer/tabs/ResourceSection';

export function TypesSection() {
  const { event } = useEventContext();
  const { data, isPending, error, refetch } = useQuery(eventQueries(event.id).types);
  const editable = eventPermissions(event).canEditDetailsAndSetup;
  const [editing, setEditing] = useState<RegistrationType | null>(null);
  const [creating, setCreating] = useState(false);
  const [removing, setRemoving] = useState<RegistrationType | null>(null);

  const list = (data ?? []).slice().sort((a, b) => a.sortOrder - b.sortOrder);

  // There is no delete: an inactive type is hidden from new registrations.
  const removal = useSave(
    ({ id: typeId, name, description, capacity, sortOrder }: RegistrationType) =>
      client.PUT('/api/organizer/events/{eventId}/registration-types/{typeId}', {
        params: { path: { eventId: event.id, typeId } },
        body: { name, description, capacity, sortOrder, active: false },
      }),
    [eventQueries(event.id).types.queryKey],
    'Registration type removed.',
    'Could not remove type.',
  );

  const remove = async () => {
    if (removing) {
      await removal.run(removing);
    }
  };

  return (
    <ResourceSection
      title="Registration types"
      description="Offer types like General, VIP, or Student, each with its own capacity."
      action={
        editable ? (
          <Button size="sm" onClick={() => setCreating(true)}>
            <Plus data-icon="inline-start" />
            Add type
          </Button>
        ) : null
      }
      loading={isPending}
      error={error}
      onRetry={() => void refetch()}
      isEmpty={list.length === 0}
      emptyTitle="No registration types"
      emptyDescription="Add at least one type if you want attendees to choose one. Otherwise attendees register without choosing a type."
      emptyAction={
        editable ? (
          <Button size="sm" onClick={() => setCreating(true)}>
            Add your first type
          </Button>
        ) : null
      }
    >
      <ItemGroup className="gap-2">
        {list.map((t) => (
          <Item key={t.id} variant="outline">
            <ItemContent>
              <ItemTitle>
                {t.name}
                {!t.active ? <Badge variant="outline">Inactive</Badge> : null}
              </ItemTitle>
              {t.description ? <ItemDescription>{t.description}</ItemDescription> : null}
            </ItemContent>
            <ItemActions>
              <Badge variant="secondary">{t.capacity} seats</Badge>
              {editable ? (
                <>
                  <Button variant="ghost" size="icon-sm" aria-label={`Edit ${t.name}`} onClick={() => setEditing(t)}>
                    <Pencil />
                  </Button>
                  <Button variant="ghost" size="icon-sm" aria-label={`Remove ${t.name}`} onClick={() => setRemoving(t)}>
                    <Trash2 />
                  </Button>
                </>
              ) : null}
            </ItemActions>
          </Item>
        ))}
      </ItemGroup>

      {creating || editing ? (
        <TypeDialog
          eventId={event.id}
          existing={editing}
          nextSort={list.length}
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
        title="Remove registration type?"
        message={`"${removing?.name}" will be deactivated and hidden from new registrations.`}
        confirmLabel="Remove type"
        destructive
      />
    </ResourceSection>
  );
}

function TypeDialog({
  eventId,
  existing,
  nextSort,
  onClose,
}: {
  eventId: string;
  existing: RegistrationType | null;
  nextSort: number;
  onClose: () => void;
}) {
  // Number fields stay text so they can be cleared while typing.
  const [form, setForm] = useState({
    name: existing?.name ?? '',
    description: existing?.description ?? '',
    capacity: String(existing?.capacity ?? DEFAULT_CAPACITY),
    active: existing?.active ?? true,
    sortOrder: String(existing?.sortOrder ?? nextSort),
  });
  const { busy, run } = useSave(
    () => {
      const body: RegistrationTypeRequest = {
        ...form,
        capacity: Number(form.capacity),
        sortOrder: Number(form.sortOrder),
      };
      return existing
        ? client.PUT('/api/organizer/events/{eventId}/registration-types/{typeId}', {
          params: { path: { eventId, typeId: existing.id } },
          body,
        })
        : client.POST('/api/organizer/events/{eventId}/registration-types', { params: { path: { eventId } }, body });
    },
    [eventQueries(eventId).types.queryKey],
    existing ? 'Type updated.' : 'Type added.',
    'Could not save type.',
  );

  const save = async () => {
    if (!form.name.trim()) {
      return toast.error('Name is required.');
    }

    if (parseWholeNumber(form.capacity, 1) === null) {
      return toast.error('Capacity must be a whole number, 1 or more.');
    }

    if (parseWholeNumber(form.sortOrder, 0) === null) {
      return toast.error('Sort order must be a whole number, 0 or more.');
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
          <DialogTitle>{existing ? 'Edit registration type' : 'New registration type'}</DialogTitle>
        </DialogHeader>
        <FieldGroup>
          <Field>
            <FieldLabel htmlFor="type-name">Name</FieldLabel>
            <Input
              id="type-name"
              value={form.name}
              onChange={(e) => setForm({ ...form, name: e.target.value })}
              placeholder="General Admission"
              required
            />
          </Field>
          <Field>
            <FieldLabel htmlFor="type-description">Description</FieldLabel>
            <Textarea
              id="type-description"
              rows={2}
              value={form.description}
              onChange={(e) => setForm({ ...form, description: e.target.value })}
              placeholder="What this type includes"
            />
          </Field>
          <div className="grid grid-cols-2 gap-4">
            <Field>
              <FieldLabel htmlFor="type-capacity">Capacity</FieldLabel>
              <Input
                id="type-capacity"
                type="number"
                min={1}
                value={form.capacity}
                onChange={(e) => setForm({ ...form, capacity: e.target.value })}
                required
              />
            </Field>
            <Field>
              <FieldLabel htmlFor="type-sort">Sort order</FieldLabel>
              <Input
                id="type-sort"
                type="number"
                min={0}
                value={form.sortOrder}
                onChange={(e) => setForm({ ...form, sortOrder: e.target.value })}
              />
            </Field>
          </div>
          <Field orientation="horizontal">
            <Switch id="type-active" checked={form.active} onCheckedChange={(active) => setForm({ ...form, active })} />
            <FieldLabel htmlFor="type-active">Active (available to attendees)</FieldLabel>
          </Field>
        </FieldGroup>
        <DialogFooter>
          <Button variant="ghost" onClick={onClose} disabled={busy}>
            Cancel
          </Button>
          <Button onClick={() => void save()} disabled={busy}>
            {busy ? <Spinner data-icon="inline-start" aria-hidden /> : null}
            {existing ? 'Save' : 'Add type'}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
