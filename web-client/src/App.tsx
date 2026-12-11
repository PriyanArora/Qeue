import { QueryClientProvider, type QueryClient } from '@tanstack/react-query';
import { RouterProvider, type RouterProviderProps } from 'react-router';
import { Toaster } from '@/components/ui/sonner';
import { AuthProvider } from '@/lib/auth';

interface AppProps extends Pick<RouterProviderProps, 'router'> {
  queryClient: QueryClient;
}

/** The app's providers around a router built from `routes`, shared by main.tsx and the tests. */
export function App({ router, queryClient }: AppProps) {
  return (
    <QueryClientProvider client={queryClient}>
      <AuthProvider>
        <RouterProvider router={router} />
        <Toaster />
      </AuthProvider>
    </QueryClientProvider>
  );
}
