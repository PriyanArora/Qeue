import type { QuestionType } from '@/lib/types';
import { QuestionField } from '@/pages/events/QuestionField';

interface Question {
  id: string;
  questionText: string;
  questionType: QuestionType;
  required: boolean;
}

type Answers = Record<string, string>;

const REQUIRED_MESSAGE = 'This question is required.';

/** The error of each required question left blank, keyed by question id. */
export function requiredAnswerErrors(questions: Question[], answers: Answers): Record<string, string> {
  return Object.fromEntries(
    questions.filter((q) => q.required && !(answers[q.id] ?? '').trim()).map((q) => [q.id, REQUIRED_MESSAGE]),
  );
}

/** The fields of a registration or survey form, one per question, each showing its own error. */
export function QuestionList({
  idPrefix,
  questions,
  answers,
  onAnswersChange,
  errors,
}: {
  idPrefix: string;
  questions: Question[];
  answers: Answers;
  onAnswersChange: (update: (prev: Answers) => Answers) => void;
  errors: Record<string, string>;
}) {
  return questions.map((q) => (
    <QuestionField
      key={q.id}
      id={`${idPrefix}-${q.id}`}
      label={q.questionText}
      type={q.questionType}
      required={q.required}
      value={answers[q.id] ?? ''}
      onChange={(v) => onAnswersChange((prev) => ({ ...prev, [q.id]: v }))}
      error={errors[q.id]}
    />
  ));
}
