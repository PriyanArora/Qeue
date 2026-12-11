import { useState } from 'react';
import { Plus, Trash2, MessageSquareText, BarChart3, Star } from 'lucide-react';
import { toast } from 'sonner';
import { useQuery } from '@tanstack/react-query';
import { api, client, errorMessage, PAGED_LIST } from '@/lib/api';
import { eventQueries } from '@/pages/organizer/eventQueries';
import { useSave } from '@/pages/organizer/tabs/useSave';
import type { Survey, SurveyQuestionRequest } from '@/lib/types';
import { QUESTION_TYPES, isKeyOf, questionTypeLabel, countLabel } from '@/lib/labels';
import { formatDateTime } from '@/lib/datetime';
import { eventPermissions } from '@/lib/eventPermissions';
import { useEventContext } from '@/pages/organizer/eventContext';
import { PageLoading } from '@/components/layout/Page';
import { LoadMoreButton } from '@/components/LoadMoreButton';
import { Alert, AlertAction, AlertTitle } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Checkbox } from '@/components/ui/checkbox';
import {
  Dialog,
  DialogClose,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from '@/components/ui/dialog';
import { Empty, EmptyContent, EmptyDescription, EmptyHeader, EmptyMedia, EmptyTitle } from '@/components/ui/empty';
import { Field, FieldGroup, FieldLabel } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { Item, ItemActions, ItemContent, ItemDescription, ItemGroup, ItemTitle } from '@/components/ui/item';
import { NativeSelect, NativeSelectOption } from '@/components/ui/native-select';
import { Spinner } from '@/components/ui/spinner';

const RATING_MAX = 5;

export function SurveysTab() {
  const { event } = useEventContext();
  const { data, isPending, error, refetch } = useQuery(eventQueries(event.id).surveys);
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

      {isPending ? (
        <PageLoading />
      ) : error ? (
        <Alert variant="destructive">
          <AlertTitle>{errorMessage(error, 'Something went wrong.')}</AlertTitle>
          <AlertAction>
            <Button size="xs" variant="outline" onClick={() => void refetch()}>Retry</Button>
          </AlertAction>
        </Alert>
      ) : surveys.length === 0 ? (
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
      ) : (
        <ItemGroup className="gap-3">
          {surveys.map((s) => (
            <Item key={s.id} variant="outline">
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
      )}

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
  const [questions, setQuestions] = useState<SurveyQuestionRequest[]>([
    { questionText: '', questionType: 'RATING_1_TO_5', required: true, sortOrder: 0 },
  ]);

  const addQuestion = () =>
    setQuestions((q) => [...q, { questionText: '', questionType: 'TEXT', required: false, sortOrder: q.length }]);
  const removeQuestion = (i: number) =>
    setQuestions((q) => q.filter((_, idx) => idx !== i).map((x, idx) => ({ ...x, sortOrder: idx })));
  const update = (i: number, patch: Partial<SurveyQuestionRequest>) =>
    setQuestions((q) => q.map((x, idx) => (idx === i ? { ...x, ...patch } : x)));

  const cleaned = questions
    .filter((q) => q.questionText.trim())
    .map((q, i) => ({ ...q, questionText: q.questionText.trim(), sortOrder: i }));
  const { busy, run } = useSave(
    () =>
      client.POST('/api/organizer/events/{eventId}/surveys', {
        params: { path: { eventId } },
        body: { title: title.trim(), questions: cleaned },
      }),
    [eventQueries(eventId).surveys.queryKey],
    'Survey created.',
    'Could not create survey.',
  );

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
    <Dialog open onOpenChange={(open) => {
      if (!open) {
        onClose();
      }
    }}>
      <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-xl">
        <DialogHeader>
          <DialogTitle>Create survey</DialogTitle>
          <DialogDescription>Ask attendees questions after the event.</DialogDescription>
        </DialogHeader>

        <FieldGroup>
          <Field>
            <FieldLabel htmlFor="survey-title">Survey title</FieldLabel>
            <Input
              id="survey-title"
              value={title}
              onChange={(e) => setTitle(e.target.value)}
              placeholder="Post-event feedback"
              required
            />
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
              <Item key={i} variant="outline" className="items-start">
                <span className="pt-1.5 text-sm font-semibold text-muted-foreground">{i + 1}</span>
                <ItemContent className="gap-3">
                  <Input
                    value={q.questionText}
                    onChange={(e) => update(i, { questionText: e.target.value })}
                    placeholder="How would you rate the event?"
                    aria-label={`Question ${i + 1}`}
                  />
                  <div className="flex flex-wrap items-center gap-4">
                    <NativeSelect
                      aria-label={`Question ${i + 1} type`}
                      value={q.questionType}
                      onChange={(e) => isKeyOf(questionTypeLabel, e.target.value) && update(i, { questionType: e.target.value })}
                    >
                      {QUESTION_TYPES.map((t) => (
                        <NativeSelectOption key={t} value={t}>{questionTypeLabel[t]}</NativeSelectOption>
                      ))}
                    </NativeSelect>
                    <Field orientation="horizontal" className="w-auto">
                      <Checkbox
                        id={`question-${i}-required`}
                        checked={q.required}
                        onCheckedChange={(checked) => update(i, { required: checked })}
                      />
                      <FieldLabel htmlFor={`question-${i}-required`}>Required</FieldLabel>
                    </Field>
                  </div>
                </ItemContent>
                {questions.length > 1 ? (
                  <ItemActions>
                    <Button size="icon-sm" variant="ghost" onClick={() => removeQuestion(i)} aria-label={`Remove question ${i + 1}`}>
                      <Trash2 />
                    </Button>
                  </ItemActions>
                ) : null}
              </Item>
            ))}
          </div>
        </FieldGroup>

        <DialogFooter>
          <DialogClose render={<Button variant="ghost" disabled={busy} />}>Cancel</DialogClose>
          <Button onClick={() => void save()} disabled={busy}>
            {busy ? <Spinner data-icon="inline-start" aria-hidden /> : null}
            Create survey
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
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
  const { data, isPending, error, refetch } = submissionsQuery;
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
        {isPending ? (
          <PageLoading />
        ) : error ? (
          <Alert variant="destructive">
            <AlertTitle>{errorMessage(error, 'Something went wrong.')}</AlertTitle>
            <AlertAction>
              <Button size="xs" variant="outline" onClick={() => void refetch()}>Retry</Button>
            </AlertAction>
          </Alert>
        ) : submissions.length === 0 ? (
          <Empty>
            <EmptyHeader>
              <EmptyMedia variant="icon"><MessageSquareText /></EmptyMedia>
              <EmptyTitle>No submissions yet</EmptyTitle>
              <EmptyDescription>Submissions will appear here once attendees submit the survey.</EmptyDescription>
            </EmptyHeader>
          </Empty>
        ) : (
          <ItemGroup className="gap-3">
            {submissions.map((sub) => (
              <Item key={sub.submissionId} variant="muted" className="flex-col items-stretch">
                <ItemDescription>Submitted {formatDateTime(sub.submittedAt)}</ItemDescription>
                <ul className="flex flex-col gap-2.5">
                  {sub.answers.map((a, i) => {
                    const question = questionById(a.questionId);
                    const rating = a.ratingValue;
                    return (
                      <li key={i}>
                        <p className="text-xs font-medium text-muted-foreground">{question?.questionText ?? 'Question'}</p>
                        {question?.questionType === 'RATING_1_TO_5' && rating != null ? (
                          <span className="mt-0.5 inline-flex items-center gap-1 text-sm" aria-label={`${rating} out of ${RATING_MAX}`}>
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
        )}
        <LoadMoreButton query={submissionsQuery} />
      </DialogContent>
    </Dialog>
  );
}
