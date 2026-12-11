import { useState } from 'react';
import { useMutation, useQueryClient, type QueryKey } from '@tanstack/react-query';
import { toast } from 'sonner';
import { ApiError, errorMessage } from '@/lib/api';

/**
 * Runs a save as a mutation that refreshes the `changes` queries and toasts the outcome. `run()` resolves true on success.
 * `fields` holds the server's field errors from the last run.
 */
export function useSave<TInput = void>(
  save: (input: TInput) => Promise<unknown>,
  changes: QueryKey[],
  successMessage: string,
  fallback: string,
) {
  const queryClient = useQueryClient();
  const [fields, setFields] = useState<Record<string, string>>({});
  const { mutateAsync, isPending } = useMutation({
    mutationFn: save,
    onSuccess: () => Promise.all(changes.map((queryKey) => queryClient.invalidateQueries({ queryKey }))),
  });

  const run = async (input: TInput): Promise<boolean> => {
    setFields({});

    try {
      await mutateAsync(input);
      toast.success(successMessage);
      return true;
    } catch (err) {
      toast.error(errorMessage(err, fallback));
      setFields(err instanceof ApiError && err.fields ? err.fields : {});
      return false;
    }
  };

  return { busy: isPending, run, fields };
}
