import { useState } from 'react';
import { Plus, Trash2, MessageSquareText, BarChart3, Star } from 'lucide-react';
import { toast } from 'sonner';
import { organizerApi, ApiError } from '../../../lib/api';
import { useApi } from '../../../hooks/useApi';
import type { QuestionType, Survey, SurveyQuestionRequest, SurveyStatus } from '../../../lib/types';
import { formatDateTime, isKeyOf, questionTypeLabel, surveyStatusMeta } from '../../../lib/format';
import { useEventContext } from '../EventManageLayout';
import { PageLoading } from '../../../components/layout/Page';
import { Alert, AlertAction, AlertTitle } from '@/components/ui/alert';
import { Badge } from '@/components/ui/badge';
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

const QUESTION_TYPES: QuestionType[] = ['TEXT', 'LONG_TEXT', 'YES_NO', 'RATING_1_TO_5'];
const SURVEY_STATUSES: SurveyStatus[] = ['DRAFT', 'ACTIVE', 'CLOSED'];
const RATING_MAX = 5;

export function SurveysTab() {
  const { event } = useEventContext();
  const { data, loading, error, reload } = useApi((s) => organizerApi.surveys(event.id, s), [event.id]);
  const [creating, setCreating] = useState(false);
  const [responsesFor, setResponsesFor] = useState<Survey | null>(null);

  const surveys = data ?? [];

  return (
    <div className="space-y-5">
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div>
          <h2 className="text-lg font-semibold tracking-tight">Surveys</h2>
          <p className="text-sm text-muted-foreground">
            Collect post-event feedback. Only one survey should be ACTIVE at a time for the public page.
          </p>
        </div>
        <Button size="sm" onClick={() => setCreating(true)}>
          <Plus />
          Create survey
        </Button>
      </div>

      {loading ? (
        <PageLoading />
      ) : error ? (
        <Alert variant="destructive">
          <AlertTitle>{error}</AlertTitle>
          <AlertAction>
            <Button size="xs" variant="outline" onClick={reload}>Retry</Button>
          </AlertAction>
        </Alert>
      ) : surveys.length === 0 ? (
        <Empty>
          <EmptyHeader>
            <EmptyMedia variant="icon"><MessageSquareText /></EmptyMedia>
            <EmptyTitle>No surveys yet</EmptyTitle>
            <EmptyDescription>Create a survey to gather feedback after your event.</EmptyDescription>
          </EmptyHeader>
          <EmptyContent>
            <Button size="sm" onClick={() => setCreating(true)}>Create your first survey</Button>
          </EmptyContent>
        </Empty>
      ) : (
        <ItemGroup className="gap-3">
          {surveys.map((s) => (
            <Item key={s.id} variant="outline">
              <ItemContent>
                <ItemTitle>
                  {s.title}
                  <Badge variant={surveyStatusMeta[s.status].variant}>{surveyStatusMeta[s.status].label}</Badge>
                </ItemTitle>
                <ItemDescription>{s.questions.length} question(s)</ItemDescription>
              </ItemContent>
              <ItemActions>
                <Button size="sm" variant="outline" onClick={() => setResponsesFor(s)}>
                  <BarChart3 />
                  View responses
                </Button>
              </ItemActions>
            </Item>
          ))}
        </ItemGroup>
      )}

      {creating ? (
        <CreateSurveyDialog eventId={event.id} onClose={() => setCreating(false)} onSaved={reload} />
      ) : null}
      {responsesFor ? (
        <ResponsesDialog eventId={event.id} survey={responsesFor} onClose={() => setResponsesFor(null)} />
      ) : null}
    </div>
  );
}

function CreateSurveyDialog({
  eventId,
  onClose,
  onSaved,
}: {
  eventId: string;
  onClose: () => void;
  onSaved: () => void;
}) {
  const [title, setTitle] = useState('');
  const [status, setStatus] = useState<SurveyStatus>('DRAFT');
  const [questions, setQuestions] = useState<SurveyQuestionRequest[]>([
    { questionText: '', questionType: 'RATING_1_TO_5', required: true, sortOrder: 0 },
  ]);
  const [busy, setBusy] = useState(false);

  const addQuestion = () =>
    setQuestions((q) => [...q, { questionText: '', questionType: 'TEXT', required: false, sortOrder: q.length }]);
  const removeQuestion = (i: number) =>
    setQuestions((q) => q.filter((_, idx) => idx !== i).map((x, idx) => ({ ...x, sortOrder: idx })));
  const update = (i: number, patch: Partial<SurveyQuestionRequest>) =>
    setQuestions((q) => q.map((x, idx) => (idx === i ? { ...x, ...patch } : x)));

  const save = async () => {
    if (!title.trim()) return toast.error('Survey title is required.');
    const cleaned = questions.filter((q) => q.questionText.trim());
    if (cleaned.length === 0) return toast.error('Add at least one question.');
    setBusy(true);
    try {
      await organizerApi.createSurvey(eventId, {
        title: title.trim(),
        status,
        questions: cleaned.map((q, i) => ({ ...q, questionText: q.questionText.trim(), sortOrder: i })),
      });
      toast.success('Survey created.');
      onSaved();
      onClose();
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : 'Could not create survey.');
    } finally {
      setBusy(false);
    }
  };

  return (
    <Dialog open onOpenChange={(open) => { if (!open) onClose(); }}>
      <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-xl">
        <DialogHeader>
          <DialogTitle>Create survey</DialogTitle>
          <DialogDescription>Build a post-event feedback form.</DialogDescription>
        </DialogHeader>

        <FieldGroup>
          <div className="grid grid-cols-1 gap-4 sm:grid-cols-[1fr_180px]">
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
            <Field>
              <FieldLabel htmlFor="survey-status">Status</FieldLabel>
              <NativeSelect
                id="survey-status"
                className="w-full"
                value={status}
                onChange={(e) => isKeyOf(surveyStatusMeta, e.target.value) && setStatus(e.target.value)}
              >
                {SURVEY_STATUSES.map((s) => (
                  <NativeSelectOption key={s} value={s}>{surveyStatusMeta[s].label}</NativeSelectOption>
                ))}
              </NativeSelect>
            </Field>
          </div>

          <div className="space-y-3">
            <div className="flex items-center justify-between">
              <p className="text-sm font-medium">Questions</p>
              <Button size="sm" variant="ghost" onClick={addQuestion}>
                <Plus />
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
          <Button onClick={save} disabled={busy}>
            {busy ? <Spinner aria-hidden /> : null}
            Create survey
          </Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}

function ResponsesDialog({
  eventId,
  survey,
  onClose,
}: {
  eventId: string;
  survey: Survey;
  onClose: () => void;
}) {
  const { data, loading, error, reload } = useApi(
    (s) => organizerApi.surveyResponses(eventId, survey.id, s),
    [eventId, survey.id],
  );
  const questionById = (id: string) => survey.questions.find((q) => q.id === id);
  const submissions = data ?? [];

  return (
    <Dialog open onOpenChange={(open) => { if (!open) onClose(); }}>
      <DialogContent className="max-h-[90vh] overflow-y-auto sm:max-w-xl">
        <DialogHeader>
          <DialogTitle>{survey.title}</DialogTitle>
          <DialogDescription>{submissions.length} response(s)</DialogDescription>
        </DialogHeader>
        {loading ? (
          <PageLoading />
        ) : error ? (
          <Alert variant="destructive">
            <AlertTitle>{error}</AlertTitle>
            <AlertAction>
              <Button size="xs" variant="outline" onClick={reload}>Retry</Button>
            </AlertAction>
          </Alert>
        ) : submissions.length === 0 ? (
          <Empty>
            <EmptyHeader>
              <EmptyMedia variant="icon"><MessageSquareText /></EmptyMedia>
              <EmptyTitle>No responses yet</EmptyTitle>
              <EmptyDescription>Responses will appear here once attendees submit the survey.</EmptyDescription>
            </EmptyHeader>
          </Empty>
        ) : (
          <ItemGroup className="gap-3">
            {submissions.map((sub) => (
              <Item key={sub.submissionId} variant="muted" className="flex-col items-stretch">
                <ItemDescription>Submitted {formatDateTime(sub.submittedAt)}</ItemDescription>
                <ul className="space-y-2.5">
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
      </DialogContent>
    </Dialog>
  );
}
