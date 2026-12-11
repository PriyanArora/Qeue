import type { VariantProps } from 'class-variance-authority';
import type { badgeVariants } from '@/components/ui/badge';
import type { CheckInStatus, EventFormat, EventStatus, QuestionType, RegistrationStatus } from '@/lib/types';

/** Narrows a <select> value to a key of one of the label maps below, without a cast. */
export function isKeyOf<K extends string>(labels: Record<K, unknown>, value: string): value is K {
  return Object.hasOwn(labels, value);
}

export const EVENT_FORMATS: EventFormat[] = ['IN_PERSON', 'ONLINE', 'HYBRID'];

export const eventFormatLabel: Record<EventFormat, string> = {
  IN_PERSON: 'In person',
  ONLINE: 'Online',
  HYBRID: 'Hybrid',
};

export const QUESTION_TYPES: QuestionType[] = ['TEXT', 'LONG_TEXT', 'YES_NO', 'RATING_1_TO_5'];

export const questionTypeLabel: Record<QuestionType, string> = {
  TEXT: 'Short text',
  LONG_TEXT: 'Long text',
  YES_NO: 'Yes / No',
  RATING_1_TO_5: 'Rating (1–5)',
};

type BadgeMeta = { label: string; variant: VariantProps<typeof badgeVariants>['variant'] };

export const eventStatusMeta: Record<EventStatus, BadgeMeta> = {
  DRAFT: { label: 'Draft', variant: 'outline' },
  PUBLISHED: { label: 'Published', variant: 'default' },
  CANCELLED: { label: 'Cancelled', variant: 'destructive' },
};

export const registrationStatusMeta: Record<RegistrationStatus, BadgeMeta> = {
  CONFIRMED: { label: 'Confirmed', variant: 'default' },
  CANCELLED: { label: 'Cancelled', variant: 'destructive' },
};

export const checkInMeta: Record<CheckInStatus, BadgeMeta> = {
  NOT_CHECKED_IN: { label: 'Not checked in', variant: 'secondary' },
  CHECKED_IN: { label: 'Checked in', variant: 'default' },
};

/** A count with its noun, plural unless the count is 1. */
export function countLabel(count: number, noun: string): string {
  return `${count} ${count === 1 ? noun : `${noun}s`}`;
}

/** Avatar initials: first and last word, or the first two letters of a single word. */
export function initials(name: string): string {
  const [first, ...rest] = name.trim().split(/\s+/).filter(Boolean);

  if (!first) {
    return '?';
  }

  const last = rest.at(-1);

  if (!last) {
    return first.slice(0, 2).toUpperCase();
  }

  return (first.charAt(0) + last.charAt(0)).toUpperCase();
}
