import { Button } from '@/components/ui/button';

interface PagedQuery {
  hasNextPage: boolean;
  isFetchingNextPage: boolean;
  fetchNextPage: () => unknown;
}

/** Loads the next page of a paged list, shown only while one is left. */
export function LoadMoreButton({ query }: { query: PagedQuery }) {
  if (!query.hasNextPage) {
    return null;
  }

  return (
    <div className="mt-6 flex justify-center">
      <Button variant="outline" disabled={query.isFetchingNextPage} onClick={() => void query.fetchNextPage()}>
        Load more
      </Button>
    </div>
  );
}
