import { useState } from 'react';
import type { QueryKey } from '@tanstack/react-query';
import {
  AlertDialog,
  AlertDialogAction,
  AlertDialogCancel,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from '@/components/ui/alert-dialog';
import { Spinner } from '@/components/ui/spinner';
import { useSave } from '@/hooks/useSave';

/** Yes/no confirmation that runs `action` on `target` as a save, stays open until it settles and closes only on success. */
export function ConfirmDialog<T>({
  target,
  onClose,
  action,
  changes,
  success,
  fallback,
  title,
  message,
  confirmLabel,
  destructive = false,
}: {
  target: T | null;
  onClose: () => void;
  action: (target: T) => Promise<unknown>;
  changes: QueryKey[];
  success: string;
  fallback: string;
  title: string;
  message: (target: T) => string;
  confirmLabel: string;
  destructive?: boolean;
}) {
  const { busy, run } = useSave(action, changes, success, fallback);
  // Keep the last target so the exit animation doesn't show a cleared item.
  const [shown, setShown] = useState(target);

  if (target !== null && target !== shown) {
    setShown(target);
  }

  const confirm = async () => {
    if (target !== null && (await run(target))) {
      onClose();
    }
  };

  return (
    <AlertDialog open={target !== null} onOpenChange={(next) => {
      if (!next && !busy) {
        onClose();
      }
    }}>
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle>{title}</AlertDialogTitle>
          <AlertDialogDescription>{shown === null ? null : message(shown)}</AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel disabled={busy}>Cancel</AlertDialogCancel>
          <AlertDialogAction variant={destructive ? 'destructive' : 'default'} disabled={busy} onClick={() => void confirm()}>
            {busy ? <Spinner data-icon="inline-start" aria-hidden /> : null}
            {confirmLabel}
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  );
}
