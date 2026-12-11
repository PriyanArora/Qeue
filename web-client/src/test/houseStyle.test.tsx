import { ESLint } from 'eslint';
import { describe, expect, it } from 'vitest';

const LINT_TIMEOUT_MS = 30_000;

// Snippets are linted at this file's path, so the type-aware rules see them inside the project.
const eslint = new ESLint({ cwd: new URL('../..', import.meta.url).pathname });
const filePath = new URL(import.meta.url).pathname;

async function ruleIdsFor(code: string): Promise<(string | null)[]> {
  const [result] = await eslint.lintText(code, { filePath });
  return (result?.messages ?? []).map((message) => message.ruleId);
}

const houseShape = `export function pick(flag: boolean): number {
  if (flag) {
    return 1;
  }

  return 0;
}
`;

const rejected: [string, string, string][] = [
  ['an if without braces (WEB2)', 'curly', 'export function pick(flag: boolean): number {\n  if (flag) return 1;\n\n  return 0;\n}\n'],
  ['a block body on one line (WEB2)', '@stylistic/brace-style', 'export function pick(flag: boolean): number {\n  if (flag) { return 1; }\n\n  return 0;\n}\n'],
  ['a missing blank line before an if (WEB2)', '@stylistic/padding-line-between-statements', 'export function pick(flag: boolean): number {\n  const one = 1;\n  if (flag) {\n    return one;\n  }\n\n  return 0;\n}\n'],
  ['a missing blank line after a loop (WEB2)', '@stylistic/padding-line-between-statements', 'export function sum(values: number[]): number {\n  let total = 0;\n\n  for (const value of values) {\n    total += value;\n  }\n  return total;\n}\n'],
  ['a missing blank line before an exported function (WEB2)', '@stylistic/padding-line-between-statements', "import { EVENT_FORMATS } from '@/lib/labels';\nexport function formats() {\n  return EVENT_FORMATS;\n}\n"],
  ['a blank line after an opening brace (WEB2)', '@stylistic/padded-blocks', 'export function one(): number {\n\n  return 1;\n}\n'],
  ['a floating promise (WEB2)', '@typescript-eslint/no-floating-promises', 'export function start(): void {\n  Promise.resolve(1);\n}\n'],
  ['an image without alt text (WEB2)', 'jsx-a11y-x/alt-text', 'export function Logo() {\n  return <img src="/logo.svg" />;\n}\n'],
  ['a relative import (WEB1)', 'no-restricted-imports', "import { cn } from './cn';\n\nexport const join = cn;\n"],
];

describe('house style lint', () => {
  it.each(rejected)('lint rejects %s', async (_name, ruleId, code) => {
    expect(await ruleIdsFor(code)).toContain(ruleId);
  }, LINT_TIMEOUT_MS);

  it('lint accepts the house shape (WEB2)', async () => {
    expect(await ruleIdsFor(houseShape)).toEqual([]);
  }, LINT_TIMEOUT_MS);
});
