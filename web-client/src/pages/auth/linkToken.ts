/** The token from an emailed link's `#token=` fragment, which never reaches a server log. */
export function tokenFrom(hash: string): string | null {
  return new URLSearchParams(hash.slice(1)).get('token') || null;
}
