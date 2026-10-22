import { formatInTimeZone, fromZonedTime } from 'date-fns-tz';
import type {
  CheckInStatus,
  EventFormat,
  EventStatus,
  QuestionType,
  RegistrationStatus,
  SurveyStatus,
} from './types';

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
  const parts = name.trim().split(/\s+/).filter(Boolean);
  if (parts.length === 0) return '?';
  if (parts.length === 1) return parts[0].slice(0, 2).toUpperCase();
  return (parts[0][0] + parts[parts.length - 1][0]).toUpperCase();
}

export function isPast(iso: string): boolean {
  const d = new Date(iso);
  return !Number.isNaN(d.getTime()) && d.getTime() < Date.now();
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

export const eventFormatLabel: Record<EventFormat, string> = {
  IN_PERSON: 'In person',
  ONLINE: 'Online',
  HYBRID: 'Hybrid',
};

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

export const surveyStatusMeta: Record<SurveyStatus, BadgeMeta> = {
  DRAFT: { label: 'Draft', variant: 'outline' },
  ACTIVE: { label: 'Active', variant: 'default' },
  CLOSED: { label: 'Closed', variant: 'secondary' },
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
