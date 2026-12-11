import { useSearchParams } from 'react-router';

/** Filters kept in the URL, so Back and reload keep them. Each change replaces the entry, so Back leaves the page. */
export function useSearchFilters() {
  const [params, setParams] = useSearchParams();

  const setFilter = (key: string, value: string | null) => {
    setParams(
      (prev) => {
        const next = new URLSearchParams(prev);

        if (value) {
          next.set(key, value);
        } else {
          next.delete(key);
        }

        return next;
      },
      { replace: true },
    );
  };

  return [params, setFilter] as const;
}
