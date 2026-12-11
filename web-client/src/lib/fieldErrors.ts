import { ApiError } from '@/lib/api';

type FieldErrors = Record<string, string>;

/** Moves each server error under `list[i]...` to the id of the i-th item the client sent, and keeps every other key. */
export function fieldsBySentIndex(fields: FieldErrors, list: string, sentIds: string[]): FieldErrors {
  const itemKey = new RegExp(`^${list}\\[(\\d+)\\]`);

  return Object.fromEntries(
    Object.entries(fields).map(([key, message]) => {
      const index = itemKey.exec(key)?.[1];
      const sentId = index === undefined ? undefined : sentIds[Number(index)];
      return [sentId ?? key, message];
    }),
  );
}

/** The server's field errors on a submit of answers, each moved to the question its answer was sent for. */
export function answerErrors(err: unknown, sent: { questionId: string }[]): FieldErrors {
  return err instanceof ApiError && err.fields ? fieldsBySentIndex(err.fields, 'answers', sent.map((a) => a.questionId)) : {};
}
