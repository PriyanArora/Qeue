import { useState, type FormEvent } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { generatePath, Link, useParams } from 'react-router';
import { AlertCircle, CheckCircle2, Ticket } from 'lucide-react';
import { toast } from 'sonner';
import { api, ApiError, errorMessage, publicApi } from '@/lib/api';
import { formatDate, formatTime } from '@/lib/datetime';
import { eventPermissions } from '@/lib/eventPermissions';
import { eventSeatKeys } from '@/lib/query';
import type { Registration, RegistrationAnswerRequest } from '@/lib/types';
import { Container, PageHeader, PageLoading } from '@/components/layout/Page';
import { QuestionList, requiredAnswerErrors } from '@/pages/events/QuestionList';
import { OutcomeScreen } from '@/pages/events/OutcomeScreen';
import { Alert, AlertAction, AlertTitle } from '@/components/ui/alert';
import { Button, buttonVariants } from '@/components/ui/button';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import {
  Field,
  FieldContent,
  FieldDescription,
  FieldError,
  FieldLabel,
  FieldLegend,
  FieldSet,
  FieldTitle,
} from '@/components/ui/field';
import { RadioGroup, RadioGroupItem } from '@/components/ui/radio-group';
import { Spinner } from '@/components/ui/spinner';
import { PATHS } from '@/paths';

function idempotencyKey(): string {
  return `reg-${crypto.randomUUID()}`;
}

export function EventRegisterPage() {
  const { eventId = '' } = useParams();

  const queryClient = useQueryClient();
  const byEvent = { params: { path: { eventId } } };
  const eventLoad = publicApi.useQuery('get', '/api/events/{eventId}', byEvent);
  const typesLoad = publicApi.useQuery('get', '/api/events/{eventId}/registration-types', byEvent);
  const questionsLoad = publicApi.useQuery('get', '/api/events/{eventId}/registration-questions', byEvent);
  const { data: event } = eventLoad;
  const { data: types } = typesLoad;
  const { data: questions } = questionsLoad;
  // Submitting before the types load would send a null type, so wait for all three.
  const loads = [eventLoad, typesLoad, questionsLoad];
  const initialLoading = loads.some((l) => l.isPending);
  const error = loads.find((l) => l.error)?.error ?? null;
  const register = api.useMutation('post', '/api/events/{eventId}/registrations', {
    onSuccess: () =>
      Promise.all(
        [api.queryOptions('get', '/api/me/registrations').queryKey, ...eventSeatKeys(eventId)].map((queryKey) =>
          queryClient.invalidateQueries({ queryKey }),
        ),
      ),
  });

  const reload = () => {
    for (const l of loads) {
      if (l.error) {
        void l.refetch();
      }
    }
  };

  const activeTypes = types ?? [];
  const activeQuestions = questions ?? [];

  const [typeId, setTypeId] = useState('');
  const [answers, setAnswers] = useState<Record<string, string>>({});
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
  const [submitting, setSubmitting] = useState(false);
  const [result, setResult] = useState<Registration | null>(null);
  // One key per form mount, so a retried submit replays the same registration.
  const [registrationKey] = useState(idempotencyKey);

  if (initialLoading) {
    return <PageLoading label="Loading registration…" />;
  }

  if (error || !event || !types || !questions) {
    return (
      <Container>
        <Alert variant="destructive">
          <AlertCircle />
          <AlertTitle>{errorMessage(error, 'Event not found.')}</AlertTitle>
          <AlertAction>
            <Button variant="outline" size="xs" onClick={reload}>
              Retry
            </Button>
          </AlertAction>
        </Alert>
      </Container>
    );
  }

  const eventPath = generatePath(PATHS.event, { eventId });

  const { cancelled, registrationOpen } = eventPermissions(event);

  if (!registrationOpen) {
    return (
      <OutcomeScreen
        icon={AlertCircle}
        title="Registration closed"
        description={
          cancelled
            ? 'This event has been cancelled and is no longer accepting registrations.'
            : 'This event has already started and is no longer accepting registrations.'
        }
      >
        <Link to={eventPath} className={buttonVariants({ variant: 'outline' })}>
          Back to event
        </Link>
      </OutcomeScreen>
    );
  }

  if (result) {
    return <RegistrationOutcome registration={result} eventTitle={event.title} eventPath={eventPath} />;
  }

  const validate = (): boolean => {
    const errs: Record<string, string> = {};

    if (activeTypes.length > 0 && !typeId) {
      errs.type = 'Please choose a registration type.';
    }

    Object.assign(errs, requiredAnswerErrors(activeQuestions, answers));

    setFieldErrors(errs);
    return Object.keys(errs).length === 0;
  };

  const submit = async (e: FormEvent) => {
    e.preventDefault();

    if (!validate()) {
      return;
    }

    setSubmitting(true);

    try {
      const answerList: RegistrationAnswerRequest[] = activeQuestions
        .flatMap((q) => {
          const answerText = (answers[q.id] ?? '').trim();
          return answerText ? [{ questionId: q.id, answerText }] : [];
        });
      const registration = await register.mutateAsync({
        params: { path: { eventId } },
        body: { idempotencyKey: registrationKey, registrationTypeId: typeId || null, answers: answerList },
      });
      setResult(registration);
    } catch (err) {
      toast.error(errorMessage(err, 'Could not complete registration.'));

      if (err instanceof ApiError && err.fields) {
        setFieldErrors(err.fields);
      }
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <Container size="md">
      <title>Register | qeue</title>
      <PageHeader
        breadcrumbs={[
          { label: 'Events', to: PATHS.events },
          { label: event.title, to: eventPath },
          { label: 'Register' },
        ]}
        title="Complete your registration"
        description={`${formatDate(event.startsAt, event.timezone)} · ${formatTime(event.startsAt, event.timezone)}`}
      />

      <form onSubmit={(e) => void submit(e)} noValidate className="flex flex-col gap-6">
        {activeTypes.length > 0 ? (
          <Card>
            <CardContent>
              <FieldSet>
                <FieldLegend>Registration type</FieldLegend>
                <RadioGroup value={typeId} onValueChange={(v) => setTypeId(String(v))} aria-invalid={Boolean(fieldErrors.type)}>
                  {activeTypes.map((t) => (
                    <FieldLabel key={t.id} htmlFor={`type-${t.id}`}>
                      <Field orientation="horizontal">
                        <FieldContent>
                          <FieldTitle>{t.name}</FieldTitle>
                          <FieldDescription>
                            {t.description ? `${t.description} · ` : ''}
                            {t.capacity} seats
                          </FieldDescription>
                        </FieldContent>
                        <RadioGroupItem id={`type-${t.id}`} value={t.id} />
                      </Field>
                    </FieldLabel>
                  ))}
                </RadioGroup>
                <FieldError>{fieldErrors.type}</FieldError>
              </FieldSet>
            </CardContent>
          </Card>
        ) : null}

        {activeQuestions.length > 0 ? (
          <Card>
            <CardHeader>
              <CardTitle>A few questions</CardTitle>
            </CardHeader>
            <CardContent className="flex flex-col gap-5">
              <QuestionList
                idPrefix="q"
                questions={activeQuestions}
                answers={answers}
                onAnswersChange={setAnswers}
                errors={fieldErrors}
              />
            </CardContent>
          </Card>
        ) : null}

        <div className="flex items-center justify-between gap-4">
          <Link to={eventPath} className={buttonVariants({ variant: 'ghost' })}>
            Cancel
          </Link>
          <Button type="submit" size="lg" disabled={submitting}>
            {submitting ? <Spinner data-icon="inline-start" aria-hidden /> : <Ticket data-icon="inline-start" />}
            Confirm registration
          </Button>
        </div>
      </form>
    </Container>
  );
}

/** The register result: confirmed, or a replayed key whose registration was cancelled since. */
function RegistrationOutcome({
  registration,
  eventTitle,
  eventPath,
}: {
  registration: Registration;
  eventTitle: string;
  eventPath: string;
}) {
  const replayCancelled = registration.status === 'CANCELLED';
  return (
    <OutcomeScreen
      icon={replayCancelled ? AlertCircle : CheckCircle2}
      title={replayCancelled ? 'This registration was cancelled' : "You're registered!"}
      description={
        replayCancelled
          ? `This form already registered you for ${eventTitle}, and that registration has been cancelled since.`
          : `You're confirmed for ${eventTitle}. Your ticket is in My registrations.`
      }
    >
      <Link to={PATHS.myRegistrations} className={buttonVariants()}>
        <Ticket />
        View my tickets
      </Link>
      <Link to={eventPath} className={buttonVariants({ variant: 'ghost' })}>
        Back to event
      </Link>
    </OutcomeScreen>
  );
}
