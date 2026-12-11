// Short names for the generated contract types. Run `npm run gen:api` after editing contracts/openapi.
import type { Event, Identity, Registration as Reg } from '@/lib/api-types';

type IdentitySchemas = Identity.components['schemas'];
type EventSchemas = Event.components['schemas'];
type RegSchemas = Reg.components['schemas'];

export type User = IdentitySchemas['User'];
export type AuthResponse = IdentitySchemas['AuthResponse'];
export type Role = IdentitySchemas['Role'];
export type RegisterRequest = IdentitySchemas['RegisterRequest'];
export type LoginRequest = IdentitySchemas['LoginRequest'];
export type ProblemDetail = IdentitySchemas['ProblemDetail'];

export type PageMetadata = EventSchemas['PageMetadata'];
export type EventSummary = EventSchemas['EventSummary'];
export type EventDetail = EventSchemas['EventDetail'];
export type EventRequest = EventSchemas['EventRequest'];
export type EventFormat = EventSchemas['EventFormat'];
export type EventStatus = EventSchemas['EventStatus'];

export type RegistrationQuestionRequest = EventSchemas['RegistrationQuestionRequest'];
export type RegistrationQuestion = EventSchemas['RegistrationQuestion'];
export type QuestionType = EventSchemas['QuestionType'];
export type RegistrationTypeRequest = EventSchemas['RegistrationTypeRequest'];
export type RegistrationType = EventSchemas['RegistrationType'];

export type SpeakerRequest = EventSchemas['SpeakerRequest'];
export type Speaker = EventSchemas['Speaker'];
export type SessionRequest = EventSchemas['SessionRequest'];
export type Session = EventSchemas['Session'];
export type SessionStatus = EventSchemas['SessionStatus'];

export type SurveyQuestionRequest = EventSchemas['SurveyQuestionRequest'];
export type Survey = EventSchemas['Survey'];

export type RegistrationAnswerRequest = RegSchemas['RegistrationAnswerRequest'];
export type Registration = RegSchemas['Registration'];
export type RegistrationPage = RegSchemas['RegistrationPage'];
export type RegistrationStatus = RegSchemas['RegistrationStatus'];
export type CheckInStatus = RegSchemas['CheckInStatus'];
export type Ticket = RegSchemas['Ticket'];
export type CheckInResponse = RegSchemas['CheckInResponse'];
export type Analytics = RegSchemas['Analytics'];
export type SurveyAnswerRequest = RegSchemas['SurveyAnswerRequest'];

// Query params for the organizer attendee list.
export type RegistrationListParams = NonNullable<Reg.operations['listOrganizerRegistrations']['parameters']['query']>;
