import { useState, type FormEvent } from 'react';
import { generatePath, Link, useParams } from 'react-router';
import { AlertCircle, CheckCircle2, MessageSquareText } from 'lucide-react';
import { toast } from 'sonner';
import { api, ApiError, errorMessage, publicApi } from '@/lib/api';
import type { SurveyAnswerRequest } from '@/lib/types';
import { Container, PageHeader, PageLoading } from '@/components/layout/Page';
import { QuestionList, requiredAnswerErrors } from '@/pages/events/QuestionList';
import { OutcomeScreen } from '@/pages/events/OutcomeScreen';
import { Alert, AlertAction, AlertDescription, AlertTitle } from '@/components/ui/alert';
import { Button, buttonVariants } from '@/components/ui/button';
import { Card, CardContent } from '@/components/ui/card';
import { Spinner } from '@/components/ui/spinner';
import { PATHS } from '@/paths';

export function EventSurveyPage() {
  const { eventId = '' } = useParams();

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
      <OutcomeScreen
        icon={MessageSquareText}
        title="No active survey"
        description="There isn't an open survey for this event right now. Check back after the event."
      >
        <Link to={eventPath} className={buttonVariants({ variant: 'outline', size: 'sm' })}>
          Back to event
        </Link>
      </OutcomeScreen>
    );
  }

  if (done) {
    return (
      <OutcomeScreen icon={CheckCircle2} title="Thank you!" description="Your feedback has been recorded.">
        <Link to={eventPath} className={buttonVariants({ variant: 'outline' })}>
          Back to event
        </Link>
      </OutcomeScreen>
    );
  }

  const questions = survey.questions.slice().sort((a, b) => a.sortOrder - b.sortOrder);

  const submit = async (e: FormEvent) => {
    e.preventDefault();

    const errs = requiredAnswerErrors(questions, answers);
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
            <QuestionList
              idPrefix="sq"
              questions={questions}
              answers={answers}
              onAnswersChange={setAnswers}
              errors={fieldErrors}
            />
          </CardContent>
        </Card>
        <div className="mt-5 flex justify-end">
          <Button type="submit" size="lg" disabled={submitting}>
            {submitting ? <Spinner data-icon="inline-start" aria-hidden /> : null}
            Submit feedback
          </Button>
        </div>
      </form>
    </Container>
  );
}
