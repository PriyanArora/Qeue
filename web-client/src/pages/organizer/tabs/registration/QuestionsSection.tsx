import { useState } from 'react';
import { toast } from 'sonner';
import { Pencil, Plus, Trash2 } from 'lucide-react';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { FormDialog } from '@/pages/organizer/tabs/FormDialog';
import { Field, FieldError, FieldGroup, FieldLabel } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { Item, ItemActions, ItemContent, ItemDescription, ItemGroup, ItemTitle } from '@/components/ui/item';
import { NativeSelect, NativeSelectOption } from '@/components/ui/native-select';
import { Switch } from '@/components/ui/switch';
import { useQuery } from '@tanstack/react-query';
import { client } from '@/lib/api';
import { eventQueries } from '@/pages/organizer/eventQueries';
import { useSave } from '@/hooks/useSave';
import { SortOrderField } from '@/pages/organizer/tabs/registration/SortOrderField';
import type { RegistrationQuestion, RegistrationQuestionRequest } from '@/lib/types';
import { QUESTION_TYPES, isKeyOf, questionTypeLabel } from '@/lib/labels';
import { parseWholeNumber } from '@/pages/organizer/tabs/numberField';
import { useEventContext } from '@/pages/organizer/eventContext';
import { eventPermissions } from '@/lib/eventPermissions';
import { ConfirmDialog } from '@/components/ConfirmDialog';
import { ResourceSection } from '@/pages/organizer/tabs/ResourceSection';

export function QuestionsSection() {
  const { event } = useEventContext();
  const listQuery = useQuery(eventQueries(event.id).questions);
  const { data } = listQuery;
  const editable = eventPermissions(event).canEditDetailsAndSetup;
  const [editing, setEditing] = useState<RegistrationQuestion | 'new' | null>(null);
  const [removing, setRemoving] = useState<RegistrationQuestion | null>(null);

  const list = data ?? [];

  return (
    <ResourceSection
      title="Registration questions"
      description="Collect extra info from attendees during registration."
      action={
        editable ? (
          <Button size="sm" onClick={() => setEditing('new')}>
            <Plus data-icon="inline-start" />
            Add question
          </Button>
        ) : null
      }
      query={listQuery}
      isEmpty={list.length === 0}
      emptyTitle="No questions yet"
      emptyDescription="Add questions to gather dietary needs, t-shirt sizes, or anything else."
      emptyAction={
        editable ? (
          <Button size="sm" onClick={() => setEditing('new')}>
            Add your first question
          </Button>
        ) : null
      }
      dialogs={
        <>
          {editing ? (
            <QuestionDialog
              eventId={event.id}
              existing={editing === 'new' ? null : editing}
              nextSort={list.length}
              onClose={() => setEditing(null)}
            />
          ) : null}
          <ConfirmDialog
            target={removing}
            onClose={() => setRemoving(null)}
            action={({ id: questionId, questionText, questionType, required, sortOrder }) =>
              client.PUT('/api/organizer/events/{eventId}/registration-questions/{questionId}', {
                params: { path: { eventId: event.id, questionId } },
                body: { questionText, questionType, required, sortOrder, active: false },
              })}
            changes={[eventQueries(event.id).questions.queryKey]}
            success="Question removed."
            fallback="Could not remove question."
            title="Remove question?"
            message={() => 'This question will be deactivated and hidden from new registrations.'}
            confirmLabel="Remove question"
            destructive
          />
        </>
      }
    >
      <ItemGroup className="gap-2">
        {list.map((q) => (
          <Item role="listitem" key={q.id} variant="outline">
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
  const { busy, run, fields } = useSave(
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
    <FormDialog
      title={existing ? 'Edit question' : 'New question'}
      submitLabel={existing ? 'Save' : 'Add question'}
      busy={busy}
      onSave={() => void save()}
      onClose={onClose}
    >
      <FieldGroup>
        <Field>
          <FieldLabel htmlFor="question-text">Question</FieldLabel>
          <Input
            id="question-text"
            aria-invalid={Boolean(fields.questionText)}
            value={form.questionText}
            onChange={(e) => setForm({ ...form, questionText: e.target.value })}
            placeholder="Any dietary restrictions?"
            required
          />
          <FieldError>{fields.questionText}</FieldError>
        </Field>
        <div className="grid grid-cols-2 gap-4">
          <Field>
            <FieldLabel htmlFor="question-type">Answer type</FieldLabel>
            <NativeSelect
              id="question-type"
              aria-invalid={Boolean(fields.questionType)}
              value={form.questionType}
              onChange={(e) => isKeyOf(questionTypeLabel, e.target.value) && setForm({ ...form, questionType: e.target.value })}
            >
              {QUESTION_TYPES.map((t) => (
                <NativeSelectOption key={t} value={t}>
                  {questionTypeLabel[t]}
                </NativeSelectOption>
              ))}
            </NativeSelect>
            <FieldError>{fields.questionType}</FieldError>
          </Field>
          <SortOrderField
            id="question-sort"
            value={form.sortOrder}
            error={fields.sortOrder}
            onChange={(sortOrder) => setForm({ ...form, sortOrder })}
          />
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
    </FormDialog>
  );
}
