import { useMemo, useState, type FormEvent } from 'react';
import { Link, useParams } from 'react-router';
import { AlertCircle, CheckCircle2, Ticket } from 'lucide-react';
import { toast } from 'sonner';
import { eventsApi, registrationsApi, ApiError, errorMessage } from '@/lib/api';
import { useApi } from '@/hooks/useApi';
import { formatDate, formatTime, hasStarted } from '@/lib/datetime';
import type { RegistrationAnswer } from '@/lib/types';
import { Container, PageHeader, PageLoading } from '@/components/layout/Page';
import { QuestionField } from '@/pages/events/QuestionField';
import { Alert, AlertAction, AlertTitle } from '@/components/ui/alert';
import { Button, buttonVariants } from '@/components/ui/button';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import { Empty, EmptyContent, EmptyDescription, EmptyHeader, EmptyMedia, EmptyTitle } from '@/components/ui/empty';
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

/** A unique idempotency key for registration submissions. */
function idempotencyKey(): string {
  return `reg-${crypto.randomUUID()}`;
}

export function EventRegisterPage() {
  const { eventId = '' } = useParams();

  const eventLoad = useApi((s) => eventsApi.get(eventId, s), [eventId]);
  const typesLoad = useApi((s) => eventsApi.types(eventId, s), [eventId]);
  const questionsLoad = useApi((s) => eventsApi.questions(eventId, s), [eventId]);
  const { data: event } = eventLoad;
  const { data: types } = typesLoad;
  const { data: questions } = questionsLoad;
  // Submitting before the types load would send a null type, so wait for all three.
  const loads = [eventLoad, typesLoad, questionsLoad];
  const initialLoading = loads.some((l) => l.initialLoading);
  const error = loads.find((l) => l.error)?.error ?? null;
  const reload = () => {
    for (const l of loads) {
      if (l.error) {
        l.reload();
      }
    }
  };

  const activeTypes = useMemo(
    () => (types ?? []).filter((t) => t.active).sort((a, b) => a.sortOrder - b.sortOrder),
    [types],
  );
  const activeQuestions = useMemo(
    () => (questions ?? []).filter((q) => q.active).sort((a, b) => a.sortOrder - b.sortOrder),
    [questions],
  );

  const [typeId, setTypeId] = useState('');
  const [answers, setAnswers] = useState<Record<string, string>>({});
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
  const [submitting, setSubmitting] = useState(false);
  const [done, setDone] = useState(false);
  // One key per form mount, so a retried submit replays the same registration (CAP-8).
  const [registrationKey] = useState(idempotencyKey);

  if (initialLoading) {
    return <PageLoading label="Loading registration…" />;
  }

  if (error || !event || !types || !questions) {
    return (
      <Container>
        <Alert variant="destructive">
          <AlertCircle />
          <AlertTitle>{error ?? 'Event not found.'}</AlertTitle>
          <AlertAction>
            <Button variant="outline" size="xs" onClick={reload}>
              Retry
            </Button>
          </AlertAction>
        </Alert>
      </Container>
    );
  }

  const eventPath = `/events/${eventId}`;

  const cancelled = event.status === 'CANCELLED';

  if (cancelled || hasStarted(event.startsAt)) {
    return (
      <Container size="md">
        <Empty className="border">
          <EmptyHeader>
            <EmptyMedia variant="icon">
              <AlertCircle />
            </EmptyMedia>
            <EmptyTitle>Registration closed</EmptyTitle>
            <EmptyDescription>
              {cancelled
                ? 'This event has been cancelled and is no longer accepting registrations.'
                : 'This event has already started and is no longer accepting registrations.'}
            </EmptyDescription>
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

  if (done) {
    return (
      <Container size="md">
        <Empty className="border">
          <EmptyHeader>
            <EmptyMedia variant="icon">
              <CheckCircle2 />
            </EmptyMedia>
            <EmptyTitle className="text-xl">You're registered!</EmptyTitle>
            <EmptyDescription>
              You're confirmed for {event.title}. Your ticket is available in your tickets.
            </EmptyDescription>
          </EmptyHeader>
          <EmptyContent>
            <Link to="/my/registrations" className={buttonVariants()}>
              <Ticket />
              View my tickets
            </Link>
            <Link to={eventPath} className={buttonVariants({ variant: 'ghost' })}>
              Back to event
            </Link>
          </EmptyContent>
        </Empty>
      </Container>
    );
  }

  const validate = (): boolean => {
    const errs: Record<string, string> = {};

    if (activeTypes.length > 0 && !typeId) {
      errs.type = 'Please choose a registration type.';
    }

    for (const q of activeQuestions) {
      if (q.required && !(answers[q.id] ?? '').trim()) {
        errs[q.id] = 'This question is required.';
      }
    }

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
      const answerList: RegistrationAnswer[] = activeQuestions
        .flatMap((q) => {
          const answerText = (answers[q.id] ?? '').trim();
          return answerText ? [{ questionId: q.id, answerText }] : [];
        });
      await registrationsApi.register(eventId, {
        idempotencyKey: registrationKey,
        registrationTypeId: typeId || null,
        answers: answerList,
      });
      setDone(true);
      toast.success("You're registered! Your ticket is ready.");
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
          { label: 'Events', to: '/events' },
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
              {activeQuestions.map((q) => (
                <QuestionField
                  key={q.id}
                  id={`q-${q.id}`}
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
        ) : null}

        <div className="flex items-center justify-between gap-4">
          <Link to={eventPath} className={buttonVariants({ variant: 'ghost' })}>
            Cancel
          </Link>
          <Button type="submit" size="lg" disabled={submitting}>
            {submitting ? <Spinner aria-hidden /> : <Ticket />}
            Confirm registration
          </Button>
        </div>
      </form>
    </Container>
  );
}
