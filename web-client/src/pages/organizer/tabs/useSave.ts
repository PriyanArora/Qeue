import { useState } from 'react';
import { toast } from 'sonner';
import { errorMessage } from '@/lib/api';

/**
 * Wraps a save call with a busy flag and success/error toasts.
 * `run()` resolves true when the call succeeded, so the caller can close its dialog.
 */
export function useSave(save: () => Promise<unknown>, successMessage: string, fallback: string) {
  const [busy, setBusy] = useState(false);

  const run = async (): Promise<boolean> => {
    setBusy(true);

    try {
      await save();
      toast.success(successMessage);
      return true;
    } catch (err) {
      toast.error(errorMessage(err, fallback));
      return false;
    } finally {
      setBusy(false);
    }
  };

  return { busy, run };
}
