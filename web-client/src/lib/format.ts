import { formatInTimeZone, fromZonedTime } from 'date-fns-tz';
import type {
  CheckInStatus,
  EventFormat,
  EventStatus,
  QuestionType,
  RegistrationStatus,
} from './types';

/** True once `startsAt` has passed. Registration closes then; registration-service enforces it, this only shows it. */
export function hasStarted(startsAt: string): boolean {
  return new Date(startsAt).getTime() <= Date.now();
}

/** Format an ISO instant in a given IANA timezone (falls back to local). */
export function formatDateTime(iso: string, timezone?: string): string {
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return iso;
  return new Intl.DateTimeFormat('en-US', {
    weekday: 'short',
    month: 'short',
    day: 'numeric',
    year: 'numeric',
    hour: 'numeric',
    minute: '2-digit',
    timeZone: timezone || undefined,
    timeZoneName: timezone ? 'short' : undefined,
  }).format(d);
}

export function formatDate(iso: string, timezone?: string): string {
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return iso;
  return new Intl.DateTimeFormat('en-US', {
    weekday: 'short',
    month: 'short',
    day: 'numeric',
    year: 'numeric',
    timeZone: timezone || undefined,
  }).format(d);
}

export function formatTime(iso: string, timezone?: string): string {
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return iso;
  return new Intl.DateTimeFormat('en-US', {
    hour: 'numeric',
    minute: '2-digit',
    timeZone: timezone || undefined,
  }).format(d);
}

/** Avatar initials: first and last word, or the first two letters of a single word. */
export function initials(name: string): string {
  const [first, ...rest] = name.trim().split(/\s+/).filter(Boolean);
  if (!first) return '?';
  const last = rest.at(-1);
  if (!last) return first.slice(0, 2).toUpperCase();
  return (first.charAt(0) + last.charAt(0)).toUpperCase();
}

/** ISO instant -> datetime-local input value, as wall-clock time in the event's timezone. */
export function toZonedInputValue(iso: string | undefined, timezone: string): string {
  if (!iso || Number.isNaN(new Date(iso).getTime())) return '';
  return formatInTimeZone(iso, timezone, "yyyy-MM-dd'T'HH:mm");
}

/** datetime-local input value (wall-clock time in the event's timezone) -> ISO instant. */
export function fromZonedInputValue(value: string, timezone: string): string {
  if (!value) return '';
  const d = fromZonedTime(value, timezone);
  return Number.isNaN(d.getTime()) ? '' : d.toISOString();
}

// ----- Labels & badge styling -----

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

type BadgeMeta = { label: string; variant: 'default' | 'secondary' | 'destructive' | 'outline' };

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

/** A unique idempotency key for registration submissions. */
export function idempotencyKey(): string {
  return `reg-${crypto.randomUUID()}`;
}

/** Whole number from a form field kept as text, or null when empty, fractional or below `min`. */
export function parseWholeNumber(text: string, min: number): number | null {
  const n = Number(text);
  return text.trim() !== '' && Number.isInteger(n) && n >= min ? n : null;
}
