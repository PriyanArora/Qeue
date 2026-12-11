import { formatInTimeZone, fromZonedTime } from 'date-fns-tz';

const LOCALE = 'en-US';

/** True once `startsAt` has passed, when registration closes on the server. */
export function hasStarted(startsAt: string): boolean {
  return new Date(startsAt).getTime() <= Date.now();
}

const DATE_PARTS: Intl.DateTimeFormatOptions = { weekday: 'short', month: 'short', day: 'numeric', year: 'numeric' };
const TIME_PARTS: Intl.DateTimeFormatOptions = { hour: 'numeric', minute: '2-digit' };

/** An ISO instant shown with `parts` in the IANA `timezone`, or the browser zone when none is given. */
function format(iso: string, parts: Intl.DateTimeFormatOptions, timezone?: string): string {
  const d = new Date(iso);

  if (Number.isNaN(d.getTime())) {
    return iso;
  }

  return new Intl.DateTimeFormat(LOCALE, { ...parts, timeZone: timezone || undefined }).format(d);
}

export function formatDateTime(iso: string, timezone?: string): string {
  return format(iso, { ...DATE_PARTS, ...TIME_PARTS, timeZoneName: timezone ? 'short' : undefined }, timezone);
}

export function formatDate(iso: string, timezone?: string): string {
  return format(iso, DATE_PARTS, timezone);
}

export function formatTime(iso: string, timezone?: string): string {
  return format(iso, TIME_PARTS, timezone);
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
