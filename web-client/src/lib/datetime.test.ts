import { describe, expect, it } from 'vitest';
import { fromZonedInputValue, toZonedInputValue } from '@/lib/datetime';

describe('datetime-local round-trip in the event timezone', () => {
  const instant = '2026-06-20T18:00:00.000Z';
  const halifaxWallClock = '2026-06-20T15:00';

  it('shows the instant as wall-clock time in the event timezone, not the browser zone', () => {
    expect(toZonedInputValue(instant, 'America/Halifax')).toBe(halifaxWallClock);
  });

  it('reads the input back as an instant in the event timezone', () => {
    expect(fromZonedInputValue(halifaxWallClock, 'America/Halifax')).toBe(instant);
  });
});
