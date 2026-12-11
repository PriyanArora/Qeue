import { useState } from 'react';
import { Plus, Trash2, MessageSquareText, BarChart3, Star } from 'lucide-react';
import { toast } from 'sonner';
import { useQuery } from '@tanstack/react-query';
import { api, client, PAGED_LIST } from '@/lib/api';
import { QueryState } from '@/components/QueryState';
import { eventQueries } from '@/pages/organizer/eventQueries';
import { useSave } from '@/hooks/useSave';
import type { Survey, SurveyQuestionRequest } from '@/lib/types';
import { QUESTION_TYPES, isKeyOf, questionTypeLabel, countLabel } from '@/lib/labels';
import { formatDateTime } from '@/lib/datetime';
import { eventPermissions } from '@/lib/eventPermissions';
import { fieldsBySentIndex } from '@/lib/fieldErrors';
import { useEventContext } from '@/pages/organizer/eventContext';
import { LoadMoreButton } from '@/components/LoadMoreButton';
import { Button } from '@/components/ui/button';
import { Checkbox } from '@/components/ui/checkbox';
import { Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle } from '@/components/ui/dialog';
import { FormDialog } from '@/pages/organizer/tabs/FormDialog';
import { Empty, EmptyContent, EmptyDescription, EmptyHeader, EmptyMedia, EmptyTitle } from '@/components/ui/empty';
import { Field, FieldError, FieldGroup, FieldLabel } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { Item, ItemActions, ItemContent, ItemDescription, ItemGroup, ItemTitle } from '@/components/ui/item';
import { NativeSelect, NativeSelectOption } from '@/components/ui/native-select';

const RATING_MAX = 5;

/** A survey question being written, with a draft id that keeps its row when others are removed. */
type DraftQuestion = Omit<SurveyQuestionRequest, 'sortOrder'> & { draftId: string };

export function SurveysTab() {
  const { event } = useEventContext();
  const surveysQuery = useQuery(eventQueries(event.id).surveys);
  const { data } = surveysQuery;
  const [creating, setCreating] = useState(false);
  const [submissionsFor, setSubmissionsFor] = useState<Survey | null>(null);

  const surveys = data ?? [];
  const editable = eventPermissions(event).canEditAgendaAndSurveys;

  return (
    <div className="flex flex-col gap-5">
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div>
          <h2 className="text-lg font-semibold tracking-tight">Surveys</h2>
          <p className="text-sm text-muted-foreground">
            Collect post-event feedback. The newest survey is the one attendees answer.
          </p>
        </div>
        {editable ? (
          <Button size="sm" onClick={() => setCreating(true)}>
            <Plus data-icon="inline-start" />
            Create survey
          </Button>
        ) : null}
      </div>

      <QueryState
        query={surveysQuery}
        isEmpty={surveys.length === 0}
        empty={
          <Empty>
            <EmptyHeader>
              <EmptyMedia variant="icon"><MessageSquareText /></EmptyMedia>
              <EmptyTitle>No surveys yet</EmptyTitle>
              <EmptyDescription>Create a survey to gather feedback after your event.</EmptyDescription>
            </EmptyHeader>
            {editable ? (
              <EmptyContent>
                <Button size="sm" onClick={() => setCreating(true)}>Create your first survey</Button>
              </EmptyContent>
            ) : null}
          </Empty>
        }
      >
        <ItemGroup className="gap-3">
          {surveys.map((s) => (
            <Item role="listitem" key={s.id} variant="outline">
              <ItemContent>
                <ItemTitle>{s.title}</ItemTitle>
                <ItemDescription>{countLabel(s.questions.length, 'question')}</ItemDescription>
              </ItemContent>
              <ItemActions>
                <Button size="sm" variant="outline" onClick={() => setSubmissionsFor(s)}>
                  <BarChart3 data-icon="inline-start" />
                  View submissions
                </Button>
              </ItemActions>
            </Item>
          ))}
        </ItemGroup>
      </QueryState>

      {creating ? (
        <CreateSurveyDialog eventId={event.id} onClose={() => setCreating(false)} />
      ) : null}
      {submissionsFor ? (
        <SubmissionsDialog eventId={event.id} survey={submissionsFor} onClose={() => setSubmissionsFor(null)} />
      ) : null}
    </div>
  );
}

function CreateSurveyDialog({
  eventId,
  onClose,
}: {
  eventId: string;
  onClose: () => void;
}) {
  const [title, setTitle] = useState('');
  const [questions, setQuestions] = useState<DraftQuestion[]>(() => [
    { draftId: crypto.randomUUID(), questionText: '', questionType: 'RATING_1_TO_5', required: true },
  ]);

  const addQuestion = () =>
    setQuestions((q) => [...q, { draftId: crypto.randomUUID(), questionText: '', questionType: 'TEXT', required: false }]);
  const removeQuestion = (draftId: string) => setQuestions((q) => q.filter((x) => x.draftId !== draftId));
  const update = (draftId: string, patch: Partial<DraftQuestion>) =>
    setQuestions((q) => q.map((x) => (x.draftId === draftId ? { ...x, ...patch } : x)));

  // The list order is the sort order sent to the server.
  const sentDrafts = questions.filter((q) => q.questionText.trim());
  const cleaned: SurveyQuestionRequest[] = sentDrafts
    .map(({ questionText, questionType, required }, i) => ({ questionText: questionText.trim(), questionType, required, sortOrder: i }));
  const { busy, run, fields } = useSave(
    () =>
      client.POST('/api/organizer/events/{eventId}/surveys', {
        params: { path: { eventId } },
        body: { title: title.trim(), questions: cleaned },
      }),
    [eventQueries(eventId).surveys.queryKey],
    'Survey created.',
    'Could not create survey.',
  );

  const errors = fieldsBySentIndex(fields, 'questions', sentDrafts.map((q) => q.draftId));

  const save = async () => {
    if (!title.trim()) {
      return toast.error('Survey title is required.');
    }

    if (cleaned.length === 0) {
      return toast.error('Add at least one question.');
    }

    if (await run()) {
      onClose();
    }
  };

  return (
    <FormDialog
      title="Create survey"
      description="Ask attendees questions after the event."
      submitLabel="Create survey"
      busy={busy}
      onSave={() => void save()}
      onClose={onClose}
      className="max-h-[90vh] overflow-y-auto sm:max-w-xl"
    >
      <FieldGroup>
        <Field>
          <FieldLabel htmlFor="survey-title">Survey title</FieldLabel>
          <Input
            id="survey-title"
            aria-invalid={Boolean(errors.title)}
            value={title}
            onChange={(e) => setTitle(e.target.value)}
            placeholder="Post-event feedback"
            required
          />
          <FieldError>{errors.title}</FieldError>
        </Field>

        <div className="flex flex-col gap-3">
          <div className="flex items-center justify-between">
            <p className="text-sm font-medium">Questions</p>
            <Button size="sm" variant="ghost" onClick={addQuestion}>
              <Plus data-icon="inline-start" />
              Add question
            </Button>
          </div>
          {questions.map((q, i) => (
            <Item key={q.draftId} variant="outline" className="items-start">
              <span className="pt-1.5 text-sm font-semibold text-muted-foreground">{i + 1}</span>
              <ItemContent className="gap-3">
                <Input
                  value={q.questionText}
                  onChange={(e) => update(q.draftId, { questionText: e.target.value })}
                  placeholder="How would you rate the event?"
                  aria-label={`Question ${i + 1}`}
                  aria-invalid={Boolean(errors[q.draftId])}
                />
                <FieldError>{errors[q.draftId]}</FieldError>
                <div className="flex flex-wrap items-center gap-4">
                  <NativeSelect
                    aria-label={`Question ${i + 1} type`}
                    value={q.questionType}
                    onChange={(e) => isKeyOf(questionTypeLabel, e.target.value) && update(q.draftId, { questionType: e.target.value })}
                  >
                    {QUESTION_TYPES.map((t) => (
                      <NativeSelectOption key={t} value={t}>{questionTypeLabel[t]}</NativeSelectOption>
                    ))}
                  </NativeSelect>
                  <Field orientation="horizontal" className="w-auto">
                    <Checkbox
                      id={`question-${i}-required`}
                      checked={q.required}
                      onCheckedChange={(checked) => update(q.draftId, { required: checked })}
                    />
                    <FieldLabel htmlFor={`question-${i}-required`}>Required</FieldLabel>
                  </Field>
                </div>
              </ItemContent>
              {questions.length > 1 ? (
                <ItemActions>
                  <Button size="icon-sm" variant="ghost" onClick={() => removeQuestion(q.draftId)} aria-label={`Remove question ${i + 1}`}>
                    <Trash2 />
                  </Button>
                </ItemActions>
              ) : null}
            </Item>
          ))}
        </div>
      </FieldGroup>

    </FormDialog>
  );
}

function SubmissionsDialog({
  eventId,
  survey,
  onClose,
}: {
  eventId: string;
  survey: Survey;
  onClose: () => void;
}) {
  const submissionsQuery = api.useInfiniteQuery('get', '/api/organizer/events/{eventId}/surveys/{surveyId}/responses', {
    params: { path: { eventId, surveyId: survey.id } },
  }, PAGED_LIST);
  const { data } = submissionsQuery;
  const questionById = (id: string) => survey.questions.find((q) => q.id === id);
  const submissions = data?.pages.flatMap((page) => page.content) ?? [];
  const total = data?.pages[0]?.page.totalElements ?? 0;

  return (
    <Dialog open onOpenChange={(open) => {
      if (!open) {
        onClose();
      }
    }}>
      <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-xl">
        <DialogHeader>
          <DialogTitle>{survey.title}</DialogTitle>
          <DialogDescription>{countLabel(total, 'submission')}</DialogDescription>
        </DialogHeader>
        <QueryState
          query={submissionsQuery}
          isEmpty={submissions.length === 0}
          empty={
            <Empty>
              <EmptyHeader>
                <EmptyMedia variant="icon"><MessageSquareText /></EmptyMedia>
                <EmptyTitle>No submissions yet</EmptyTitle>
                <EmptyDescription>Submissions will appear here once attendees submit the survey.</EmptyDescription>
              </EmptyHeader>
            </Empty>
          }
        >
          <ItemGroup className="gap-3">
            {submissions.map((sub) => (
              <Item role="listitem" key={sub.submissionId} variant="muted" className="flex-col items-stretch">
                <ItemDescription>Submitted {formatDateTime(sub.submittedAt)}</ItemDescription>
                <ul className="flex flex-col gap-2.5">
                  {sub.answers.map((a) => {
                    const question = questionById(a.questionId);
                    const rating = a.ratingValue;
                    return (
                      <li key={a.questionId}>
                        <p className="text-xs font-medium text-muted-foreground">{question?.questionText ?? 'Question'}</p>
                        {question?.questionType === 'RATING_1_TO_5' && rating != null ? (
                          <span className="mt-0.5 inline-flex items-center gap-1 text-sm">
                            {Array.from({ length: RATING_MAX }, (_, n) => (
                              <Star key={n} className={n < rating ? 'size-4 fill-primary text-primary' : 'size-4 text-muted-foreground'} />
                            ))}
                            <span className="ml-1 text-muted-foreground">{rating}/{RATING_MAX}</span>
                          </span>
                        ) : (
                          <p className="mt-0.5 text-sm">{a.answerText || '-'}</p>
                        )}
                      </li>
                    );
                  })}
                </ul>
              </Item>
            ))}
          </ItemGroup>
        </QueryState>
        <LoadMoreButton query={submissionsQuery} />
      </DialogContent>
    </Dialog>
  );
}
