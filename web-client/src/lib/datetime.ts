import { formatInTimeZone, fromZonedTime } from 'date-fns-tz';

/** True once `startsAt` has passed. Registration closes then; registration-service enforces it, this only shows it. */
export function hasStarted(startsAt: string): boolean {
  return new Date(startsAt).getTime() <= Date.now();
}

/** Format an ISO instant in a given IANA timezone (falls back to local). */
export function formatDateTime(iso: string, timezone?: string): string {
  const d = new Date(iso);

  if (Number.isNaN(d.getTime())) {
    return iso;
  }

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

  if (Number.isNaN(d.getTime())) {
    return iso;
  }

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

  if (Number.isNaN(d.getTime())) {
    return iso;
  }

  return new Intl.DateTimeFormat('en-US', {
    hour: 'numeric',
    minute: '2-digit',
    timeZone: timezone || undefined,
  }).format(d);
}

/** ISO instant -> datetime-local input value, as wall-clock time in the event's timezone. */
export function toZonedInputValue(iso: string | undefined, timezone: string): string {
  if (!iso || Number.isNaN(new Date(iso).getTime())) {
    return '';
  }

  return formatInTimeZone(iso, timezone, "yyyy-MM-dd'T'HH:mm");
}

/** datetime-local input value (wall-clock time in the event's timezone) -> ISO instant. */
export function fromZonedInputValue(value: string, timezone: string): string {
  if (!value) {
    return '';
  }

  const d = fromZonedTime(value, timezone);
  return Number.isNaN(d.getTime()) ? '' : d.toISOString();
}
