import { Field, FieldError, FieldLabel } from '@/components/ui/field';
import { Input } from '@/components/ui/input';

/** The sort order input of a registration type or question, with the server's error under it. */
export function SortOrderField({
  id,
  value,
  error,
  onChange,
}: {
  id: string;
  value: string;
  error: string | undefined;
  onChange: (value: string) => void;
}) {
  return (
    <Field>
      <FieldLabel htmlFor={id}>Sort order</FieldLabel>
      <Input id={id} aria-invalid={Boolean(error)} type="number" min={0} value={value} onChange={(e) => onChange(e.target.value)} />
      <FieldError>{error}</FieldError>
    </Field>
  );
}
