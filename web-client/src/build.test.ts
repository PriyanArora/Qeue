// @vitest-environment node
import { build, type Rollup } from 'vite';
import { beforeAll, describe, expect, it } from 'vitest';

const ORGANIZER_PAGES = '/src/pages/organizer/';
const BUILD_TIMEOUT_MS = 120_000;
// The reduced-motion rule for every element, as the minifier writes it
const REDUCED_MOTION_RULE = /@media \(prefers-reduced-motion:reduce\)\{\*,:before,:after\{([^}]*)\}/;
const REDUCED_MOTION_DECLARATIONS = [
  'animation-duration:.01ms!important',
  'animation-iteration-count:1!important',
  'transition-duration:.01ms!important',
];

let files: (Rollup.OutputChunk | Rollup.OutputAsset)[] = [];

beforeAll(async () => {
  const result = await build({ build: { write: false }, logLevel: 'silent' });
  const outputs = Array.isArray(result) ? result : 'output' in result ? [result] : [];
  files = outputs.flatMap((output) => output.output);
}, BUILD_TIMEOUT_MS);

describe('production build', () => {
  it('entryChunkHasNoOrganizerModule (WEB5)', () => {
    const entry = files.find((file) => file.type === 'chunk' && file.isEntry);
    const moduleIds = entry?.type === 'chunk' ? entry.moduleIds : [];

    expect(moduleIds.length).toBeGreaterThan(0);
    expect(moduleIds.filter((id) => id.includes(ORGANIZER_PAGES))).toEqual([]);
  });

  it('reducedMotionTurnsOffAnimation (WEB16)', () => {
    const css = files
      .filter((file) => file.type === 'asset' && file.fileName.endsWith('.css'))
      .map((file) => (file.type === 'asset' ? String(file.source) : ''))
      .join('\n');

    const declarations = REDUCED_MOTION_RULE.exec(css)?.[1]?.split(';') ?? [];

    expect(declarations).toEqual(expect.arrayContaining(REDUCED_MOTION_DECLARATIONS));
  });
});
