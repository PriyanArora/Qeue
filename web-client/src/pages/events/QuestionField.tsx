import { cn } from 'cn';
import { Star } from 'lucide-react';
import type { QuestionType } from '@/lib/types';
import { Field, FieldError, FieldLabel } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { Textarea } from '@/components/ui/textarea';
import { ToggleGroup, ToggleGroupItem } from '@/components/ui/toggle-group';

const RATINGS = ['1', '2', '3', '4', '5'];

/** Input for a registration or survey question, reporting YES_NO as "YES" or "NO" and ratings as "1" to "5". */
export function QuestionField({
  id,
  label,
  type,
  required,
  value,
  onChange,
  error,
}: {
  id: string;
  label: string;
  type: QuestionType;
  required: boolean;
  value: string;
  onChange: (v: string) => void;
  error?: string;
}) {
  const invalid = Boolean(error);
  // ToggleGroup is single-select here, so the group value holds at most one entry.
  const pick = (group: string[]) => onChange(group[0] ?? '');
  return (
    <Field data-invalid={invalid}>
      {/* Toggle groups take aria-labelledby, only text inputs are labellable by htmlFor. */}
      <FieldLabel id={`${id}-label`} htmlFor={type === 'TEXT' || type === 'LONG_TEXT' ? id : undefined}>
        {label}
        {required ? (
          <>
            <span aria-hidden="true">*</span>
            {' '}
            <span className="sr-only">(required)</span>
          </>
        ) : null}
      </FieldLabel>
      {type === 'TEXT' ? (
        <Input id={id} value={value} required={required} aria-invalid={invalid} onChange={(e) => onChange(e.target.value)} />
      ) : null}
      {type === 'LONG_TEXT' ? (
        <Textarea id={id} value={value} required={required} aria-invalid={invalid} onChange={(e) => onChange(e.target.value)} />
      ) : null}
      {type === 'YES_NO' ? (
        <ToggleGroup aria-labelledby={`${id}-label`} variant="outline" value={value ? [value] : []} onValueChange={pick} className="w-full *:flex-1">
          <ToggleGroupItem value="YES">Yes</ToggleGroupItem>
          <ToggleGroupItem value="NO">No</ToggleGroupItem>
        </ToggleGroup>
      ) : null}
      {type === 'RATING_1_TO_5' ? (
        <div className="flex items-center gap-3">
          <ToggleGroup aria-labelledby={`${id}-label`} value={value ? [value] : []} onValueChange={pick}>
            {RATINGS.map((n) => (
              <ToggleGroupItem key={n} value={n} aria-label={`${n} of 5`}>
                <Star className={cn(Number(value) >= Number(n) && 'fill-current')} />
              </ToggleGroupItem>
            ))}
          </ToggleGroup>
          {value ? <span className="font-mono text-sm text-muted-foreground">{value}/5</span> : null}
        </div>
      ) : null}
      <FieldError>{error}</FieldError>
    </Field>
  );
}
