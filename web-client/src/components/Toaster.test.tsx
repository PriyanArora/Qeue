import { act, render } from '@testing-library/react';
import { toast } from 'sonner';
import { describe, expect, it } from 'vitest';
import { Toaster } from '@/components/ui/sonner';

describe('Toaster', () => {
  it('renders toasts in the dark theme without a theme provider (PLT-26)', async () => {
    const { container } = render(<Toaster />);

    act(() => {
      toast('Saved');
    });

    await expect.poll(() => container.ownerDocument.querySelector('[data-sonner-theme]')?.getAttribute('data-sonner-theme')).toBe('dark');
  });
});
