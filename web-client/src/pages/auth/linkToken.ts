import { useEffect, useState } from 'react';
import { useLocation, useNavigate } from 'react-router';

function tokenFrom(hash: string): string | null {
  return new URLSearchParams(hash.slice(1)).get('token') || null;
}

/**
 * The token from an emailed link's `#token=` fragment, which never reaches a server log.
 * It is kept in memory and removed from the address bar, and a newer link in the same tab replaces it.
 */
export function useLinkToken(): string | null {
  const { hash, pathname } = useLocation();
  const navigate = useNavigate();
  const linkedToken = tokenFrom(hash);
  const [token, setToken] = useState(linkedToken);

  if (linkedToken && linkedToken !== token) {
    setToken(linkedToken);
  }

  useEffect(() => {
    if (linkedToken) {
      void navigate(pathname, { replace: true });
    }
  }, [linkedToken, navigate, pathname]);

  return token;
}
