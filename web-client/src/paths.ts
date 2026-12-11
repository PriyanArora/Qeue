// Kept apart from routes.tsx, which imports the pages, so pages can read it without an import cycle.
import { matchPath, parsePath } from 'react-router';
import {
  BarChart3,
  CalendarRange,
  ClipboardList,
  LayoutDashboard,
  MessageSquareText,
  ScanLine,
  Settings2,
  Users,
} from 'lucide-react';
import type { Role } from '@/lib/types';

/** Every app path, static or as a React Router pattern for `generatePath`. */
export const PATHS = {
  home: '/',
  login: '/login',
  signup: '/signup',
  checkEmail: '/check-email',
  verify: '/verify',
  forgotPassword: '/forgot-password',
  resetPassword: '/reset',
  changePassword: '/account/password',
  events: '/events',
  event: '/events/:eventId',
  eventRegister: '/events/:eventId/register',
  eventSurvey: '/events/:eventId/survey',
  myRegistrations: '/my/registrations',
  forbidden: '/forbidden',
  organizer: '/organizer',
  organizerNewEvent: '/organizer/events/new',
  organizerEvent: '/organizer/events/:eventId',
} as const;

export const ROLES: Role[] = ['ATTENDEE', 'ORGANIZER'];

/** Where each role lands after sign-in when no earlier page is wanted. */
export const ROLE_HOME: Record<Role, string> = {
  ATTENDEE: PATHS.events,
  ORGANIZER: PATHS.organizer,
};

/** The paths only one role may open, each guarding every path below it too. */
export const GUARDED_PATHS = {
  ATTENDEE: [PATHS.eventRegister, PATHS.eventSurvey, PATHS.myRegistrations],
  ORGANIZER: [PATHS.organizer],
} as const satisfies Record<Role, readonly string[]>;

export type GuardedPath = (typeof GUARDED_PATHS)[Role][number];

interface NavItem {
  label: string;
  to: string;
}

const ROLE_NAV: Record<Role, NavItem[]> = {
  ATTENDEE: [{ label: 'My tickets', to: PATHS.myRegistrations }],
  ORGANIZER: [
    { label: 'Organizer dashboard', to: PATHS.organizer },
    { label: 'Create an event', to: PATHS.organizerNewEvent },
  ],
};

/** The links the header, its mobile sheet and the footer show to `role`, or to a signed-out visitor. */
export function navLinks(role: Role | null): NavItem[] {
  return [{ label: 'Browse events', to: PATHS.events }, ...(role ? ROLE_NAV[role] : [])];
}

/** The organizer event tabs, each a child route of `PATHS.organizerEvent`, with `.` as the index tab. */
export const EVENT_TABS = {
  overview: { to: '.', label: 'Overview', icon: LayoutDashboard },
  details: { to: 'details', label: 'Details', icon: Settings2 },
  registration: { to: 'registration', label: 'Registration', icon: ClipboardList },
  agenda: { to: 'agenda', label: 'Agenda', icon: CalendarRange },
  attendees: { to: 'attendees', label: 'Attendees', icon: Users },
  checkIn: { to: 'check-in', label: 'Check-in', icon: ScanLine },
  analytics: { to: 'analytics', label: 'Analytics', icon: BarChart3 },
  surveys: { to: 'surveys', label: 'Surveys', icon: MessageSquareText },
} as const;

export type EventTabPath = (typeof EVENT_TABS)[keyof typeof EVENT_TABS]['to'];

/** True when no other role guards `path`. */
export function canOpen(role: Role, path: string): boolean {
  const { pathname = '' } = parsePath(path);
  const guardedByOther = (other: Role) =>
    GUARDED_PATHS[other].some((pattern) => matchPath({ path: pattern, end: false }, pathname) !== null);
  return ROLES.every((other) => other === role || !guardedByOther(other));
}

/** `from` as a path on this origin, or null when it is not a string path or leaves the origin. */
export function sameOriginPath(from: unknown): string | null {
  if (typeof from !== 'string' || !from.startsWith('/')) {
    return null;
  }

  const url = new URL(from, window.location.origin);
  return url.origin === window.location.origin ? url.pathname + url.search + url.hash : null;
}
