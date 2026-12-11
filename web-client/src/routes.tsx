import type { IndexRouteObject, NonIndexRouteObject, RouteObject } from 'react-router';
import { AppLayout } from '@/components/layout/AppLayout';
import { PageLoading } from '@/components/layout/Page';
import { RequireAuth } from '@/components/layout/RequireAuth';
import { RootLayout } from '@/components/layout/RootLayout';
import { LandingPage } from '@/pages/LandingPage';
import { ForbiddenPage, NotFoundPage, RouteErrorPage } from '@/pages/StatusPages';
import { ChangePasswordPage } from '@/pages/account/ChangePasswordPage';
import { CheckEmailPage } from '@/pages/auth/CheckEmailPage';
import { ForgotPasswordPage } from '@/pages/auth/ForgotPasswordPage';
import { LoginPage } from '@/pages/auth/LoginPage';
import { ResetPasswordPage } from '@/pages/auth/ResetPasswordPage';
import { SignupPage } from '@/pages/auth/SignupPage';
import { VerifyEmailPage } from '@/pages/auth/VerifyEmailPage';
import { BrowseEventsPage } from '@/pages/events/BrowseEventsPage';
import { EVENT_TABS, GUARDED_PATHS, PATHS, ROLES, type EventTabPath, type GuardedPath } from '@/paths';

const TAB_PAGES: Record<EventTabPath, IndexRouteObject['lazy']> = {
  '.': async () => ({ Component: (await import('@/pages/organizer/tabs/OverviewTab')).OverviewTab }),
  details: async () => ({ Component: (await import('@/pages/organizer/tabs/EventEditTab')).EventEditTab }),
  registration: async () => ({ Component: (await import('@/pages/organizer/tabs/registration/RegistrationTab')).RegistrationTab }),
  agenda: async () => ({ Component: (await import('@/pages/organizer/tabs/agenda/AgendaTab')).AgendaTab }),
  attendees: async () => ({ Component: (await import('@/pages/organizer/tabs/AttendeesTab')).AttendeesTab }),
  'check-in': async () => ({ Component: (await import('@/pages/organizer/tabs/CheckInTab')).CheckInTab }),
  analytics: async () => ({ Component: (await import('@/pages/organizer/tabs/AnalyticsTab')).AnalyticsTab }),
  surveys: async () => ({ Component: (await import('@/pages/organizer/tabs/SurveysTab')).SurveysTab }),
};

const EVENT_TAB_ROUTES: RouteObject[] = Object.values(EVENT_TABS).map(({ to }) =>
  to === '.' ? { index: true, lazy: TAB_PAGES[to] } : { path: to, lazy: TAB_PAGES[to] },
);

// Each role-guarded path with the pages under it.
const GUARDED_PAGES: Record<GuardedPath, NonIndexRouteObject> = {
  [PATHS.eventRegister]: {
    lazy: async () => ({ Component: (await import('@/pages/events/EventRegisterPage')).EventRegisterPage }),
  },
  [PATHS.eventSurvey]: {
    lazy: async () => ({ Component: (await import('@/pages/events/EventSurveyPage')).EventSurveyPage }),
  },
  [PATHS.myRegistrations]: {
    lazy: async () => ({ Component: (await import('@/pages/attendee/MyRegistrationsPage')).MyRegistrationsPage }),
  },
  [PATHS.organizer]: {
    children: [
      {
        index: true,
        lazy: async () => ({ Component: (await import('@/pages/organizer/OrganizerDashboardPage')).OrganizerDashboardPage }),
      },
      {
        path: PATHS.organizerNewEvent,
        lazy: async () => ({ Component: (await import('@/pages/organizer/EventCreatePage')).EventCreatePage }),
      },
      {
        path: PATHS.organizerEvent,
        lazy: async () => ({ Component: (await import('@/pages/organizer/EventManageLayout')).EventManageLayout }),
        children: EVENT_TAB_ROUTES,
      },
    ],
  },
};

export const routes: RouteObject[] = [
  {
    Component: RootLayout,
    ErrorBoundary: RouteErrorPage,
    hydrateFallbackElement: <PageLoading />,
    children: [
      { path: PATHS.login, Component: LoginPage },
      { path: PATHS.signup, Component: SignupPage },
      { path: PATHS.checkEmail, Component: CheckEmailPage },
      { path: PATHS.verify, Component: VerifyEmailPage },
      { path: PATHS.forgotPassword, Component: ForgotPasswordPage },
      { path: PATHS.resetPassword, Component: ResetPasswordPage },
      {
        Component: AppLayout,
        children: [
          { index: true, Component: LandingPage },
          { path: PATHS.events, Component: BrowseEventsPage },
          {
            path: PATHS.event,
            lazy: async () => ({ Component: (await import('@/pages/events/EventDetailPage')).EventDetailPage }),
          },
          { path: PATHS.forbidden, Component: ForbiddenPage },
          { element: <RequireAuth />, children: [{ path: PATHS.changePassword, Component: ChangePasswordPage }] },
          ...ROLES.map((role) => ({
            element: <RequireAuth role={role} />,
            children: GUARDED_PATHS[role].map((path) => ({ ...GUARDED_PAGES[path], path })),
          })),
          { path: '*', Component: NotFoundPage },
        ],
      },
    ],
  },
];
