import { useState, type FormEvent } from 'react';
import { generatePath, Link, useNavigate, useParams } from 'react-router';
import { AlertCircle, CheckCircle2, MessageSquareText } from 'lucide-react';
import { toast } from 'sonner';
import { api, ApiError, errorMessage, publicApi } from '@/lib/api';
import { useAuth } from '@/lib/auth';
import type { SurveyAnswerRequest } from '@/lib/types';
import { Container, PageHeader, PageLoading } from '@/components/layout/Page';
import { QuestionField } from '@/pages/events/QuestionField';
import { Alert, AlertAction, AlertDescription, AlertTitle } from '@/components/ui/alert';
import { Button, buttonVariants } from '@/components/ui/button';
import { Card, CardContent } from '@/components/ui/card';
import { Empty, EmptyContent, EmptyDescription, EmptyHeader, EmptyMedia, EmptyTitle } from '@/components/ui/empty';
import { Spinner } from '@/components/ui/spinner';
import { PATHS } from '@/paths';

export function EventSurveyPage() {
  const { eventId = '' } = useParams();
  const navigate = useNavigate();
  const { isAuthenticated, isAttendee } = useAuth();

  const byEvent = { params: { path: { eventId } } };
  const surveyLoad = publicApi.useQuery('get', '/api/events/{eventId}/surveys/active', byEvent);
  const eventLoad = publicApi.useQuery('get', '/api/events/{eventId}', byEvent);
  const submitSurvey = api.useMutation('post', '/api/events/{eventId}/surveys/{surveyId}/responses');
  const { data: survey } = surveyLoad;
  const { data: event } = eventLoad;
  const loads = [surveyLoad, eventLoad];
  const initialLoading = loads.some((l) => l.isPending);
  // A 404 from either load means no open survey, so it shows the empty state.
  const failed = loads.find((l) => l.error && !(l.error instanceof ApiError && l.error.status === 404));

  const reload = () => {
    for (const l of loads) {
      if (l.error) {
        void l.refetch();
      }
    }
  };

  const [answers, setAnswers] = useState<Record<string, string>>({});
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
  const [submitting, setSubmitting] = useState(false);
  const [done, setDone] = useState(false);

  if (initialLoading) {
    return <PageLoading label="Loading survey…" />;
  }

  const eventPath = generatePath(PATHS.event, { eventId });

  if (failed) {
    return (
      <Container size="md">
        <Alert variant="destructive">
          <AlertCircle />
          <AlertTitle>Could not load the survey</AlertTitle>
          <AlertDescription>{errorMessage(failed.error, 'Something went wrong.')}</AlertDescription>
          <AlertAction>
            <Button variant="outline" size="xs" onClick={reload}>
              Retry
            </Button>
          </AlertAction>
        </Alert>
      </Container>
    );
  }

  if (!survey || !event) {
    return (
      <Container size="md">
        <Empty className="border">
          <EmptyHeader>
            <EmptyMedia variant="icon">
              <MessageSquareText />
            </EmptyMedia>
            <EmptyTitle>No active survey</EmptyTitle>
            <EmptyDescription>
              There isn't an open survey for this event right now. Check back after the event.
            </EmptyDescription>
          </EmptyHeader>
          <EmptyContent>
            <Link to={eventPath} className={buttonVariants({ variant: 'outline', size: 'sm' })}>
              Back to event
            </Link>
          </EmptyContent>
        </Empty>
      </Container>
    );
  }

  if (done) {
    return (
      <Container size="md">
        <Empty className="border">
          <EmptyHeader>
            <EmptyMedia variant="icon">
              <CheckCircle2 />
            </EmptyMedia>
            <EmptyTitle>Thank you!</EmptyTitle>
            <EmptyDescription>Your feedback has been recorded.</EmptyDescription>
          </EmptyHeader>
          <EmptyContent>
            <Link to={eventPath} className={buttonVariants({ variant: 'outline' })}>
              Back to event
            </Link>
          </EmptyContent>
        </Empty>
      </Container>
    );
  }

  const questions = survey.questions.slice().sort((a, b) => a.sortOrder - b.sortOrder);

  const submit = async (e: FormEvent) => {
    e.preventDefault();

    if (!isAuthenticated) {
      void navigate(PATHS.login, { state: { from: generatePath(PATHS.eventSurvey, { eventId }) } });
      return;
    }

    const errs: Record<string, string> = {};

    for (const q of questions) {
      if (q.required && !(answers[q.id] ?? '').trim()) {
        errs[q.id] = 'This question is required.';
      }
    }

    setFieldErrors(errs);

    if (Object.keys(errs).length > 0) {
      return;
    }

    setSubmitting(true);

    try {
      const answerList: SurveyAnswerRequest[] = questions.flatMap<SurveyAnswerRequest>((q) => {
        const raw = (answers[q.id] ?? '').trim();

        if (!raw) {
          return [];
        }

        return q.questionType === 'RATING_1_TO_5'
          ? [{ questionId: q.id, ratingValue: Number(raw) }]
          : [{ questionId: q.id, answerText: raw }];
      });
      await submitSurvey.mutateAsync({ params: { path: { eventId, surveyId: survey.id } }, body: { answers: answerList } });
      setDone(true);
    } catch (err) {
      toast.error(errorMessage(err, 'Could not submit your response.'));
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <Container size="md">
      <title>Survey | qeue</title>
      <PageHeader
        breadcrumbs={[
          { label: 'Events', to: PATHS.events },
          { label: event.title, to: eventPath },
          { label: 'Survey' },
        ]}
        title={survey.title}
        description="Help the organizer improve future events. It only takes a minute."
      />
      <form onSubmit={(e) => void submit(e)} noValidate>
        <Card>
          <CardContent className="flex flex-col gap-6">
            {questions.map((q) => (
              <QuestionField
                key={q.id}
                id={`sq-${q.id}`}
                label={q.questionText}
                type={q.questionType}
                required={q.required}
                value={answers[q.id] ?? ''}
                onChange={(v) => setAnswers((prev) => ({ ...prev, [q.id]: v }))}
                error={fieldErrors[q.id]}
              />
            ))}
          </CardContent>
        </Card>
        <div className="mt-5 flex justify-end">
          {isAuthenticated && !isAttendee ? (
            <p className="mr-4 self-center text-sm text-muted-foreground">Sign in as an attendee to submit feedback.</p>
          ) : null}
          <Button type="submit" size="lg" disabled={submitting || (isAuthenticated && !isAttendee)}>
            {submitting ? <Spinner data-icon="inline-start" aria-hidden /> : null}
            {isAuthenticated ? 'Submit feedback' : 'Sign in to submit'}
          </Button>
        </div>
      </form>
    </Container>
  );
}
