import { useId } from 'react';
import { Link } from 'react-router';

// Bitmap glyphs traced from .github/assets/logo.png on an 8px grid, '#' is a filled cell. Row 10 holds the Q's tail.
const GLYPHS = {
  Q: ['.######.', '.######.', '##....##', '##....##', '##....##', '##....##', '##....##', '##.##.##', '.######.', '.######.', '....##..'],
  E: ['#######', '#######', '##.....', '##.....', '#####..', '#####..', '##.....', '##.....', '#######', '#######', '.......'],
  U: ['##....##', '##....##', '##....##', '##....##', '##....##', '##....##', '##....##', '##....##', '.######.', '.######.', '........'],
};
const WORD = ['Q', 'E', 'U', 'E'] as const;
const widthOf = (letter: keyof typeof GLYPHS) => GLYPHS[letter][0]?.length ?? 0;
const GAP = 2;
const ECHO_OFFSET = 0.45;
const GLYPH_HEIGHT = GLYPHS.Q.length;

type Cell = { x: number; y: number };

const OFFSETS = WORD.map((_, i) => WORD.slice(0, i).reduce((sum, letter) => sum + widthOf(letter) + GAP, 0));

const CELLS: Cell[] = WORD.flatMap((letter, i) =>
  GLYPHS[letter].flatMap((row, y) => [...row].flatMap((ch, x) => (ch === '#' ? [{ x: (OFFSETS[i] ?? 0) + x, y }] : []))),
);
const FILLED = new Set(CELLS.map(({ x, y }) => `${x},${y}`));

const FILL_PATH = CELLS.map(({ x, y }) => `M${x} ${y}h1v1h-1z`).join('');

// Only edges that face an empty neighbour: the outline of the union, with no seams between cells.
const OUTLINE_PATH = CELLS.map(({ x, y }) =>
  [
    FILLED.has(`${x},${y - 1}`) ? '' : `M${x} ${y}h1`,
    FILLED.has(`${x},${y + 1}`) ? '' : `M${x} ${y + 1}h1`,
    FILLED.has(`${x - 1},${y}`) ? '' : `M${x} ${y}v1`,
    FILLED.has(`${x + 1},${y}`) ? '' : `M${x + 1} ${y}v1`,
  ].join(''),
).join('');

const WIDTH = WORD.reduce((sum, letter) => sum + widthOf(letter) + GAP, 0) - GAP + 2 * ECHO_OFFSET;
const HEIGHT = GLYPH_HEIGHT + 2 * ECHO_OFFSET;

/** Pixel "QEUE" wordmark: warm taupe-to-off-white gradient with a double outline echo down-right. */
export function Logo() {
  const gradientId = useId();
  return (
    <Link to="/" aria-label="QEUE home" className="inline-flex shrink-0 transition-opacity hover:opacity-80">
      <svg viewBox={`0 0 ${WIDTH} ${HEIGHT}`} className="h-6 w-auto" aria-hidden="true">
        <defs>
          <linearGradient id={gradientId} x1="0" x2="1" y1="0" y2="0">
            <stop offset="0" stopColor="#8b7f72" />
            <stop offset="1" stopColor="#efe9df" />
          </linearGradient>
        </defs>
        <g fill="none" stroke="#d8d0c4" strokeWidth="0.12">
          <path d={OUTLINE_PATH} transform={`translate(${2 * ECHO_OFFSET} ${2 * ECHO_OFFSET})`} />
          <path d={OUTLINE_PATH} transform={`translate(${ECHO_OFFSET} ${ECHO_OFFSET})`} />
        </g>
        <path d={FILL_PATH} fill={`url(#${gradientId})`} shapeRendering="crispEdges" />
      </svg>
    </Link>
  );
}
