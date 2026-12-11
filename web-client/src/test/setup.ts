import '@testing-library/jest-dom/vitest';
import { cleanup, configure } from '@testing-library/react';
import { afterEach, beforeEach, vi } from 'vitest';
import { assertNoUnmockedFetch, installFetchMock } from '@/test/fetch';

beforeEach(installFetchMock);

// Vitest globals are off, so Testing Library cannot register its own unmount between tests.
afterEach(() => {
  cleanup();
  vi.unstubAllGlobals();
  assertNoUnmockedFetch();
});

// Lazy route chunks can take longer than the 1s default to load under a parallel run.
configure({ asyncUtilTimeout: 5000 });

// jsdom has no layout, and AppLayout scrolls to top on navigation.
window.scrollTo = () => {};
