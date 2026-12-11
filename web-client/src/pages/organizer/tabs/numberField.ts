/** Whole number from a form field kept as text, or null when empty, fractional or below `min`. */
export function parseWholeNumber(text: string, min: number): number | null {
  const n = Number(text);
  return text.trim() !== '' && Number.isInteger(n) && n >= min ? n : null;
}
