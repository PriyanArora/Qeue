import '@testing-library/jest-dom/vitest';
import { cleanup, configure } from '@testing-library/react';
import { afterEach, vi } from 'vitest';

// Vitest globals are off, so Testing Library cannot register its own unmount between tests.
afterEach(cleanup);
afterEach(() => vi.unstubAllGlobals());

// Lazy route chunks can take longer than the 1s default to load under a parallel run.
configure({ asyncUtilTimeout: 5000 });

// jsdom has no layout; AppLayout scrolls to top on navigation.
window.scrollTo = () => {};
