import '@testing-library/jest-dom/vitest';
import { configure } from '@testing-library/react';

// Lazy route chunks can take longer than the 1s default to load under a parallel run.
configure({ asyncUtilTimeout: 5000 });

// jsdom has no layout; AppLayout scrolls to top on navigation.
window.scrollTo = () => {};
