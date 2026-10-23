import { useState } from 'react';
import { toast } from 'sonner';
import { Pencil, Plus, Trash2 } from 'lucide-react';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import {
  Dialog,
  DialogContent,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from '@/components/ui/dialog';
import { Field, FieldGroup, FieldLabel } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import {
  Item,
  ItemActions,
  ItemContent,
  ItemDescription,
  ItemGroup,
  ItemTitle,
} from '@/components/ui/item';
import { NativeSelect, NativeSelectOption } from '@/components/ui/native-select';
import { Spinner } from '@/components/ui/spinner';
import { Switch } from '@/components/ui/switch';
import { Textarea } from '@/components/ui/textarea';
import { organizerApi, errorMessage } from '../../../lib/api';
import { useApi } from '../../../hooks/useApi';
import { useSave } from '../../../hooks/useSave';
import type {
  QuestionType,
  RegistrationQuestion,
  RegistrationQuestionRequest,
  RegistrationType,
  RegistrationTypeRequest,
} from '../../../lib/types';
import { isKeyOf, parseWholeNumber, questionTypeLabel } from '../../../lib/format';
import { useEventContext } from '../EventManageLayout';
import { ConfirmDialog } from '../../../components/organizer/ConfirmDialog';
import { ResourceSection } from '../../../components/organizer/ResourceSection';

export function RegistrationTab() {
  return (
    <div className="flex flex-col gap-12">
      <TypesSection />
      <QuestionsSection />
    </div>
  );
}

const QUESTION_TYPES: QuestionType[] = ['TEXT', 'LONG_TEXT', 'YES_NO', 'RATING_1_TO_5'];

/* -------------------------------------------------------- registration types */
function TypesSection() {
  const { event } = useEventContext();
  const { data, initialLoading, error, reload } = useApi((s) => organizerApi.types(event.id, s), [event.id]);
  // Setup is frozen at publish (ADR 0004); the API answers 409 after that.
  const editable = event.status === 'DRAFT';
  const [editing, setEditing] = useState<RegistrationType | null>(null);
  const [creating, setCreating] = useState(false);
  const [removing, setRemoving] = useState<RegistrationType | null>(null);

  const list = (data ?? []).slice().sort((a, b) => a.sortOrder - b.sortOrder);

  const remove = async () => {
    if (!removing) return;
    try {
      // There is no delete: an inactive type is hidden from new registrations.
      const { name, description, capacity, sortOrder } = removing;
      await organizerApi.updateType(event.id, removing.id, { name, description, capacity, sortOrder, active: false });
      toast.success('Registration type removed.');
      reload();
    } catch (err) {
      toast.error(errorMessage(err, 'Could not remove type.'));
    }
  };

  return (
    <ResourceSection
      title="Registration types"
      description="Offer tiers like General, VIP, or Student, each with its own capacity."
      action={
        editable ? (
          <Button size="sm" onClick={() => setCreating(true)}>
            <Plus />
            Add type
          </Button>
        ) : null
      }
      loading={initialLoading}
      error={error}
      onRetry={reload}
      isEmpty={list.length === 0}
      emptyTitle="No registration types"
      emptyDescription="Add at least one type if you want tiered registration. Otherwise attendees register without choosing a type."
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
          onSaved={reload}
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
  onSaved,
}: {
  eventId: string;
  existing: RegistrationType | null;
  nextSort: number;
  onClose: () => void;
  onSaved: () => void;
}) {
  // Number fields stay text so they can be cleared while typing.
  const [form, setForm] = useState({
    name: existing?.name ?? '',
    description: existing?.description ?? '',
    capacity: String(existing?.capacity ?? 50),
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
        ? organizerApi.updateType(eventId, existing.id, body)
        : organizerApi.createType(eventId, body);
    },
    existing ? 'Type updated.' : 'Type added.',
    'Could not save type.',
  );

  const save = async () => {
    if (!form.name.trim()) return toast.error('Name is required.');
    if (parseWholeNumber(form.capacity, 1) === null) return toast.error('Capacity must be a whole number, 1 or more.');
    if (parseWholeNumber(form.sortOrder, 0) === null) return toast.error('Sort order must be a whole number, 0 or more.');
    if (await run()) {
      onSaved();
      onClose();
    }
  };

  return (
    <Dialog open onOpenChange={(open) => !open && onClose()}>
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
              placeholder="What this tier includes"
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
          <Button onClick={save} disabled={busy}>
            {busy ? <Spinner aria-hidden /> : null}
            {existing ? 'Save' : 'Add type'}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}

/* ---------------------------------------------------- registration questions */
function QuestionsSection() {
  const { event } = useEventContext();
  const { data, initialLoading, error, reload } = useApi((s) => organizerApi.questions(event.id, s), [event.id]);
  // Setup is frozen at publish (ADR 0004); the API answers 409 after that.
  const editable = event.status === 'DRAFT';
  const [editing, setEditing] = useState<RegistrationQuestion | null>(null);
  const [creating, setCreating] = useState(false);
  const [removing, setRemoving] = useState<RegistrationQuestion | null>(null);

  const list = (data ?? []).slice().sort((a, b) => a.sortOrder - b.sortOrder);

  const remove = async () => {
    if (!removing) return;
    try {
      const { questionText, questionType, required, sortOrder } = removing;
      await organizerApi.updateQuestion(event.id, removing.id, { questionText, questionType, required, sortOrder, active: false });
      toast.success('Question removed.');
      reload();
    } catch (err) {
      toast.error(errorMessage(err, 'Could not remove question.'));
    }
  };

  return (
    <ResourceSection
      title="Registration questions"
      description="Collect extra info from attendees during registration."
      action={
        editable ? (
          <Button size="sm" onClick={() => setCreating(true)}>
            <Plus />
            Add question
          </Button>
        ) : null
      }
      loading={initialLoading}
      error={error}
      onRetry={reload}
      isEmpty={list.length === 0}
      emptyTitle="No questions yet"
      emptyDescription="Add questions to gather dietary needs, t-shirt sizes, or anything else."
      emptyAction={
        editable ? (
          <Button size="sm" onClick={() => setCreating(true)}>
            Add your first question
          </Button>
        ) : null
      }
    >
      <ItemGroup className="gap-2">
        {list.map((q) => (
          <Item key={q.id} variant="outline">
            <ItemContent>
              <ItemTitle>
                {q.questionText}
                {q.required ? <Badge variant="secondary">Required</Badge> : null}
                {!q.active ? <Badge variant="outline">Inactive</Badge> : null}
              </ItemTitle>
              <ItemDescription>{questionTypeLabel[q.questionType]}</ItemDescription>
            </ItemContent>
            {editable ? (
              <ItemActions>
                <Button variant="ghost" size="icon-sm" aria-label={`Edit ${q.questionText}`} onClick={() => setEditing(q)}>
                  <Pencil />
                </Button>
                <Button variant="ghost" size="icon-sm" aria-label={`Remove ${q.questionText}`} onClick={() => setRemoving(q)}>
                  <Trash2 />
                </Button>
              </ItemActions>
            ) : null}
          </Item>
        ))}
      </ItemGroup>

      {creating || editing ? (
        <QuestionDialog
          eventId={event.id}
          existing={editing}
          nextSort={list.length}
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
        title="Remove question?"
        message="This question will be deactivated and hidden from new registrations."
        confirmLabel="Remove question"
        destructive
      />
    </ResourceSection>
  );
}

function QuestionDialog({
  eventId,
  existing,
  nextSort,
  onClose,
  onSaved,
}: {
  eventId: string;
  existing: RegistrationQuestion | null;
  nextSort: number;
  onClose: () => void;
  onSaved: () => void;
}) {
  const [form, setForm] = useState({
    questionText: existing?.questionText ?? '',
    questionType: existing?.questionType ?? 'TEXT',
    required: existing?.required ?? false,
    sortOrder: String(existing?.sortOrder ?? nextSort),
    active: existing?.active ?? true,
  });
  const { busy, run } = useSave(
    () => {
      const body: RegistrationQuestionRequest = { ...form, sortOrder: Number(form.sortOrder) };
      return existing
        ? organizerApi.updateQuestion(eventId, existing.id, body)
        : organizerApi.createQuestion(eventId, body);
    },
    existing ? 'Question updated.' : 'Question added.',
    'Could not save question.',
  );

  const save = async () => {
    if (!form.questionText.trim()) return toast.error('Question text is required.');
    if (parseWholeNumber(form.sortOrder, 0) === null) return toast.error('Sort order must be a whole number, 0 or more.');
    if (await run()) {
      onSaved();
      onClose();
    }
  };

  return (
    <Dialog open onOpenChange={(open) => !open && onClose()}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>{existing ? 'Edit question' : 'New question'}</DialogTitle>
        </DialogHeader>
        <FieldGroup>
          <Field>
            <FieldLabel htmlFor="question-text">Question</FieldLabel>
            <Input
              id="question-text"
              value={form.questionText}
              onChange={(e) => setForm({ ...form, questionText: e.target.value })}
              placeholder="Any dietary restrictions?"
              required
            />
          </Field>
          <div className="grid grid-cols-2 gap-4">
            <Field>
              <FieldLabel htmlFor="question-type">Answer type</FieldLabel>
              <NativeSelect
                id="question-type"
                value={form.questionType}
                onChange={(e) => isKeyOf(questionTypeLabel, e.target.value) && setForm({ ...form, questionType: e.target.value })}
              >
                {QUESTION_TYPES.map((t) => (
                  <NativeSelectOption key={t} value={t}>
                    {questionTypeLabel[t]}
                  </NativeSelectOption>
                ))}
              </NativeSelect>
            </Field>
            <Field>
              <FieldLabel htmlFor="question-sort">Sort order</FieldLabel>
              <Input
                id="question-sort"
                type="number"
                min={0}
                value={form.sortOrder}
                onChange={(e) => setForm({ ...form, sortOrder: e.target.value })}
              />
            </Field>
          </div>
          <div className="flex flex-wrap gap-6">
            <Field orientation="horizontal" className="w-auto">
              <Switch id="question-required" checked={form.required} onCheckedChange={(required) => setForm({ ...form, required })} />
              <FieldLabel htmlFor="question-required">Required</FieldLabel>
            </Field>
            <Field orientation="horizontal" className="w-auto">
              <Switch id="question-active" checked={form.active} onCheckedChange={(active) => setForm({ ...form, active })} />
              <FieldLabel htmlFor="question-active">Active</FieldLabel>
            </Field>
          </div>
        </FieldGroup>
        <DialogFooter>
          <Button variant="ghost" onClick={onClose} disabled={busy}>
            Cancel
          </Button>
          <Button onClick={save} disabled={busy}>
            {busy ? <Spinner aria-hidden /> : null}
            {existing ? 'Save' : 'Add question'}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
