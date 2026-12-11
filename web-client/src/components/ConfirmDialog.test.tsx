import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { ConfirmDialog } from '@/components/ConfirmDialog';

describe('ConfirmDialog', () => {
  it('stays open and busy until the confirm request settles, then closes', async () => {
    let finish = () => {};

    const onConfirm = () => new Promise<void>((resolve) => (finish = resolve));
    const onClose = vi.fn();
    render(
      <ConfirmDialog
        open
        onClose={onClose}
        onConfirm={onConfirm}
        title="Remove speaker?"
        message="Ada will be removed."
        confirmLabel="Remove speaker"
      />,
    );

    await userEvent.setup().click(screen.getByRole('button', { name: 'Remove speaker' }));

    expect(screen.getByRole('button', { name: 'Remove speaker' })).toBeDisabled();
    expect(screen.getByRole('button', { name: 'Cancel' })).toBeDisabled();
    expect(onClose).not.toHaveBeenCalled();

    finish();
    await waitFor(() => expect(onClose).toHaveBeenCalledOnce());
  });
});
