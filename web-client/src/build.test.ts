// @vitest-environment node
import { build } from 'vite';
import { describe, expect, it } from 'vitest';

const ORGANIZER_PAGES = '/src/pages/organizer/';
const BUILD_TIMEOUT_MS = 120_000;

describe('production build', () => {
  it('entryChunkHasNoOrganizerModule (WEB5)', async () => {
    const result = await build({ build: { write: false }, logLevel: 'silent' });
    const outputs = Array.isArray(result) ? result : 'output' in result ? [result] : [];
    const entry = outputs.flatMap((output) => output.output).find((file) => file.type === 'chunk' && file.isEntry);
    const moduleIds = entry?.type === 'chunk' ? entry.moduleIds : [];

    expect(moduleIds.length).toBeGreaterThan(0);
    expect(moduleIds.filter((id) => id.includes(ORGANIZER_PAGES))).toEqual([]);
  }, BUILD_TIMEOUT_MS);
});
