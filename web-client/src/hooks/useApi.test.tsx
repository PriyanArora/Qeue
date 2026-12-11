import { act, renderHook, waitFor } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import { useApi } from '@/hooks/useApi';

describe('useApi', () => {
  it('reports initial loading only until the first result, not during a reload', async () => {
    const fn = vi
      .fn<() => Promise<string>>()
      .mockResolvedValueOnce('first')
      .mockReturnValueOnce(new Promise(() => {})); // the reload never settles
    const { result } = renderHook(() => useApi(fn));

    expect(result.current.initialLoading).toBe(true);
    await waitFor(() => expect(result.current.data).toBe('first'));
    expect(result.current.initialLoading).toBe(false);

    act(() => result.current.reload());

    await waitFor(() => expect(fn).toHaveBeenCalledTimes(2));
    expect(result.current.data).toBe('first');
    expect(result.current.initialLoading).toBe(false);
  });
});
