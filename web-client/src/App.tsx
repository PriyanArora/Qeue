import { RouterProvider, type RouterProviderProps } from 'react-router';
import { Toaster } from '@/components/ui/sonner';
import { AuthProvider } from '@/lib/auth';

/** The app's providers around a router built from `routes`, shared by main.tsx and the tests. */
export function App({ router }: Pick<RouterProviderProps, 'router'>) {
  return (
    <AuthProvider>
      <RouterProvider router={router} />
      <Toaster />
    </AuthProvider>
  );
}
