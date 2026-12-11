import { QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { toast } from 'sonner';
import { describe, expect, it, vi } from 'vitest';
import { ConfirmDialog } from '@/components/ConfirmDialog';
import { ApiError } from '@/lib/api';
import { createQueryClient } from '@/lib/query';

const speaker = { name: 'Ada' };

function renderDialog(action: () => Promise<unknown>, onClose: () => void) {
  render(
    <QueryClientProvider client={createQueryClient()}>
      <ConfirmDialog
        target={speaker}
        onClose={onClose}
        action={action}
        changes={[]}
        success="Speaker removed."
        fallback="Could not remove speaker."
        title="Remove speaker?"
        message={(sp) => `${sp.name} will be removed.`}
        confirmLabel="Remove speaker"
      />
    </QueryClientProvider>,
  );
}

describe('ConfirmDialog', () => {
  it('stays open and busy until the confirm request settles, then closes', async () => {
    let finish = () => {};

    const action = () => new Promise<void>((resolve) => (finish = resolve));
    const onClose = vi.fn();
    const success = vi.spyOn(toast, 'success').mockImplementation(() => '');
    renderDialog(action, onClose);

    expect(screen.getByText('Ada will be removed.')).toBeInTheDocument();
    await userEvent.setup().click(screen.getByRole('button', { name: 'Remove speaker' }));

    expect(screen.getByRole('button', { name: 'Remove speaker' })).toBeDisabled();
    expect(screen.getByRole('button', { name: 'Cancel' })).toBeDisabled();
    expect(onClose).not.toHaveBeenCalled();

    finish();
    await waitFor(() => expect(onClose).toHaveBeenCalledOnce());
    expect(success).toHaveBeenCalledWith('Speaker removed.');
  });

  it('confirmKeepsDialogOpenWhenTheActionFails (WEB9)', async () => {
    const failure = vi.spyOn(toast, 'error').mockImplementation(() => '');
    const onClose = vi.fn();
    const user = userEvent.setup();
    renderDialog(() => Promise.reject(new ApiError(409, 'Speaker is on a session.')), onClose);

    await user.click(screen.getByRole('button', { name: 'Remove speaker' }));

    await waitFor(() => expect(failure).toHaveBeenCalledWith('Speaker is on a session.'));
    expect(onClose).not.toHaveBeenCalled();
    expect(screen.getByRole('button', { name: 'Cancel' })).toBeEnabled();

    await user.click(screen.getByRole('button', { name: 'Cancel' }));
    expect(onClose).toHaveBeenCalledOnce();
  });
});
