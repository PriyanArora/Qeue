import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
  type ReactNode,
} from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { client, getToken, publicClient, setToken, TOKEN_KEY, UNAUTHORIZED_EVENT } from '@/lib/api';
import type { AuthResponse, LoginRequest, RegisterRequest, User } from '@/lib/types';

function toUser({ userId, email, displayName, role }: AuthResponse): User {
  return { userId, email, displayName, role };
}

/** The user the stored token belongs to, or null when there is none or the server rejects it. */
async function loadSession(signal: AbortSignal): Promise<User | null> {
  if (!getToken()) {
    return null;
  }

  try {
    const { data } = await client.GET('/api/auth/me', { signal });
    return data ?? null;
  } catch {
    // A 401 already cleared the token in api.ts.
    return null;
  }
}

interface AuthState {
  user: User | null;
  loading: boolean;
  isAuthenticated: boolean;
  isOrganizer: boolean;
  isAttendee: boolean;
  login: (email: LoginRequest['email'], password: LoginRequest['password']) => Promise<User>;
  register: (input: RegisterRequest) => Promise<void>;
  logout: () => void;
}

const AuthContext = createContext<AuthState | undefined>(undefined);

export function AuthProvider({ children }: { children: ReactNode }) {
  const queryClient = useQueryClient();
  const [user, setUser] = useState<User | null>(null);
  // Only a stored token needs the /me round trip before the UI knows who is signed in.
  const [loading, setLoading] = useState(() => getToken() !== null);

  useEffect(() => {
    const controller = new AbortController();
    void loadSession(controller.signal).then((sessionUser) => {
      // Aborts come from unmounting.
      if (!controller.signal.aborted) {
        setUser(sessionUser);
        setLoading(false);
      }
    });
    return () => controller.abort();
  }, []);

  // Every change of signed-in user drops the cached data of the one before.
  const changeUser = useCallback(
    (next: User | null) => {
      queryClient.clear();
      setUser(next);
    },
    [queryClient],
  );

  // Another tab signing in, out or clearing storage changes the token this tab sends too.
  useEffect(() => {
    let controller = new AbortController();

    const onStorage = (e: StorageEvent) => {
      if (e.key !== TOKEN_KEY && e.key !== null) {
        return;
      }

      controller.abort();
      controller = new AbortController();
      const { signal } = controller;
      void loadSession(signal).then((sessionUser) => {
        if (!signal.aborted) {
          changeUser(sessionUser);
        }
      });
    };

    window.addEventListener('storage', onStorage);

    return () => {
      controller.abort();
      window.removeEventListener('storage', onStorage);
    };
  }, [changeUser]);

  // api.ts fires this after clearing an expired/rejected token on a 401.
  useEffect(() => {
    const onUnauthorized = () => changeUser(null);
    window.addEventListener(UNAUTHORIZED_EVENT, onUnauthorized);
    return () => window.removeEventListener(UNAUTHORIZED_EVENT, onUnauthorized);
  }, [changeUser]);

  const signIn = useCallback(
    (res: AuthResponse | undefined) => {
      // An empty 2xx carries no session, so the form shows its own fallback message.
      if (!res) {
        throw new Error('Sign-in returned no session.');
      }

      setToken(res.accessToken);
      const u = toUser(res);
      changeUser(u);
      return u;
    },
    [changeUser],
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
    changeUser(null);
  }, [changeUser]);

  const value = useMemo<AuthState>(
    () => ({
      user,
      loading,
      isAuthenticated: !!user,
      isOrganizer: user?.role === 'ORGANIZER',
      isAttendee: user?.role === 'ATTENDEE',
      login,
      register,
      logout,
    }),
    [user, loading, login, register, logout],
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
