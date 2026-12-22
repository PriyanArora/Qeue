import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useRef,
  useState,
  type ReactNode,
} from 'react';
import { useQueryClient } from '@tanstack/react-query';
import {
  ApiError,
  client,
  errorMessage,
  getToken,
  publicClient,
  setToken,
  TOKEN_KEY,
  UNAUTHORIZED_EVENT,
} from '@/lib/api';
import type { AuthResponse, LoginRequest, RegisterRequest, User } from '@/lib/types';

function toUser({ userId, email, displayName, role }: AuthResponse): User {
  return { userId, email, displayName, role };
}

interface Session {
  user: User | null;
  loading: boolean;
  /** Why the session check failed, while the stored token may still be good. */
  error: string | null;
}

const SIGNED_OUT: Session = { user: null, loading: false, error: null };
const CHECKING: Session = { user: null, loading: true, error: null };
const REJECTED_TOKEN_STATUS = 401;
const CHECK_FAILED = 'Could not check your session.';

/** The session of the stored token: signed out only without a token or when the server rejects it. */
async function loadSession(signal: AbortSignal): Promise<Session> {
  if (!getToken()) {
    return SIGNED_OUT;
  }

  try {
    const { data } = await client.GET('/api/auth/me', { signal });
    return data ? { ...SIGNED_OUT, user: data } : { ...SIGNED_OUT, error: CHECK_FAILED };
  } catch (err) {
    const rejected = err instanceof ApiError && err.status === REJECTED_TOKEN_STATUS;
    return rejected ? SIGNED_OUT : { ...SIGNED_OUT, error: errorMessage(err, CHECK_FAILED) };
  }
}

interface AuthState {
  user: User | null;
  loading: boolean;
  /** Set when the session check failed, so nobody knows yet who is signed in. */
  sessionError: string | null;
  retrySession: () => void;
  isAuthenticated: boolean;
  /** Known to be signed out, so false during a session check and after a failed one. */
  isSignedOut: boolean;
  isOrganizer: boolean;
  isAttendee: boolean;
  login: (email: LoginRequest['email'], password: LoginRequest['password']) => Promise<User>;
  register: (input: RegisterRequest) => Promise<void>;
  logout: () => void;
}

const AuthContext = createContext<AuthState | undefined>(undefined);

export function AuthProvider({ children }: { children: ReactNode }) {
  const queryClient = useQueryClient();
  // Only a stored token needs the /me round trip before the UI knows who is signed in.
  const [session, setSession] = useState(() => (getToken() ? CHECKING : SIGNED_OUT));
  const runningCheck = useRef<AbortController | null>(null);

  // Only the latest check may answer, so an aborted one shows neither a user nor an error.
  const checkSession = useCallback((apply: (checked: Session) => void) => {
    runningCheck.current?.abort();
    const controller = new AbortController();
    runningCheck.current = controller;
    void loadSession(controller.signal).then((checked) => {
      if (!controller.signal.aborted) {
        apply(checked);
      }
    });
  }, []);

  useEffect(() => {
    checkSession(setSession);
    return () => runningCheck.current?.abort();
  }, [checkSession]);

  const retrySession = useCallback(() => {
    setSession(CHECKING);
    checkSession(setSession);
  }, [checkSession]);

  // Every change of signed-in user drops the cached data of the one before.
  const changeSession = useCallback(
    (next: Session) => {
      runningCheck.current?.abort();
      queryClient.clear();
      setSession(next);
    },
    [queryClient],
  );

  // Another tab signing in, out or clearing storage changes the token this tab sends too.
  useEffect(() => {
    const onStorage = (e: StorageEvent) => {
      if (e.key === TOKEN_KEY || e.key === null) {
        checkSession(changeSession);
      }
    };

    window.addEventListener('storage', onStorage);
    return () => window.removeEventListener('storage', onStorage);
  }, [checkSession, changeSession]);

  // api.ts fires this after clearing an expired/rejected token on a 401.
  useEffect(() => {
    const onUnauthorized = () => changeSession(SIGNED_OUT);
    window.addEventListener(UNAUTHORIZED_EVENT, onUnauthorized);
    return () => window.removeEventListener(UNAUTHORIZED_EVENT, onUnauthorized);
  }, [changeSession]);

  const signIn = useCallback(
    (res: AuthResponse | undefined) => {
      // An empty 2xx carries no session, so the form shows its own fallback message.
      if (!res) {
        throw new Error('Sign-in returned no session.');
      }

      setToken(res.accessToken);
      const u = toUser(res);
      changeSession({ ...SIGNED_OUT, user: u });
      return u;
    },
    [changeSession],
  );

  const login = useCallback(
    async (email: LoginRequest['email'], password: LoginRequest['password']) => {
      const { data } = await publicClient.POST('/api/auth/login', { body: { email, password } });
      return signIn(data);
    },
    [signIn],
  );

  // Sign-up never signs in: the account waits for its email to be confirmed.
  const register = useCallback(async (input: RegisterRequest) => {
    await publicClient.POST('/api/auth/register', { body: input, parseAs: 'text' });
  }, []);

  const logout = useCallback(() => {
    setToken(null);
    changeSession(SIGNED_OUT);
  }, [changeSession]);

  const { user, loading, error: sessionError } = session;

  const value = useMemo<AuthState>(
    () => ({
      user,
      loading,
      sessionError,
      retrySession,
      isAuthenticated: !!user,
      isSignedOut: !user && !loading && !sessionError,
      isOrganizer: user?.role === 'ORGANIZER',
      isAttendee: user?.role === 'ATTENDEE',
      login,
      register,
      logout,
    }),
    [user, loading, sessionError, retrySession, login, register, logout],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthState {
  const ctx = useContext(AuthContext);

  if (!ctx) {
    throw new Error('useAuth must be used within AuthProvider');
  }

  return ctx;
}
