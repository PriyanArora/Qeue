import { useState } from 'react';
import { toast } from 'sonner';
import { Pencil, Plus, Trash2 } from 'lucide-react';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Dialog, DialogContent, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog';
import { Field, FieldGroup, FieldLabel } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { Item, ItemActions, ItemContent, ItemDescription, ItemGroup, ItemTitle } from '@/components/ui/item';
import { NativeSelect, NativeSelectOption } from '@/components/ui/native-select';
import { Spinner } from '@/components/ui/spinner';
import { Switch } from '@/components/ui/switch';
import { useQuery } from '@tanstack/react-query';
import { client } from '@/lib/api';
import { eventQueries } from '@/pages/organizer/eventQueries';
import { useSave } from '@/pages/organizer/tabs/useSave';
import type { RegistrationQuestion, RegistrationQuestionRequest } from '@/lib/types';
import { QUESTION_TYPES, isKeyOf, questionTypeLabel } from '@/lib/labels';
import { parseWholeNumber } from '@/pages/organizer/tabs/numberField';
import { useEventContext } from '@/pages/organizer/eventContext';
import { eventPermissions } from '@/lib/eventPermissions';
import { ConfirmDialog } from '@/components/ConfirmDialog';
import { ResourceSection } from '@/pages/organizer/tabs/ResourceSection';

export function QuestionsSection() {
  const { event } = useEventContext();
  const { data, isPending, error, refetch } = useQuery(eventQueries(event.id).questions);
  const editable = eventPermissions(event).canEditDetailsAndSetup;
  const [editing, setEditing] = useState<RegistrationQuestion | null>(null);
  const [creating, setCreating] = useState(false);
  const [removing, setRemoving] = useState<RegistrationQuestion | null>(null);

  const list = (data ?? []).slice().sort((a, b) => a.sortOrder - b.sortOrder);

  const removal = useSave(
    ({ id: questionId, questionText, questionType, required, sortOrder }: RegistrationQuestion) =>
      client.PUT('/api/organizer/events/{eventId}/registration-questions/{questionId}', {
        params: { path: { eventId: event.id, questionId } },
        body: { questionText, questionType, required, sortOrder, active: false },
      }),
    [eventQueries(event.id).questions.queryKey],
    'Question removed.',
    'Could not remove question.',
  );

  const remove = async () => {
    if (removing) {
      await removal.run(removing);
    }
  };

  return (
    <ResourceSection
      title="Registration questions"
      description="Collect extra info from attendees during registration."
      action={
        editable ? (
          <Button size="sm" onClick={() => setCreating(true)}>
            <Plus data-icon="inline-start" />
            Add question
          </Button>
        ) : null
      }
      loading={isPending}
      error={error}
      onRetry={() => void refetch()}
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
}: {
  eventId: string;
  existing: RegistrationQuestion | null;
  nextSort: number;
  onClose: () => void;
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
        ? client.PUT('/api/organizer/events/{eventId}/registration-questions/{questionId}', {
          params: { path: { eventId, questionId: existing.id } },
          body,
        })
        : client.POST('/api/organizer/events/{eventId}/registration-questions', { params: { path: { eventId } }, body });
    },
    [eventQueries(eventId).questions.queryKey],
    existing ? 'Question updated.' : 'Question added.',
    'Could not save question.',
  );

  const save = async () => {
    if (!form.questionText.trim()) {
      return toast.error('Question text is required.');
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
          <Button onClick={() => void save()} disabled={busy}>
            {busy ? <Spinner data-icon="inline-start" aria-hidden /> : null}
            {existing ? 'Save' : 'Add question'}
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
