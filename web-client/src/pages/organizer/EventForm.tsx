import { useState, type FormEvent, type ReactNode } from 'react';
import { toast } from 'sonner';
import { Check, ChevronsUpDown } from 'lucide-react';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import {
  Command,
  CommandEmpty,
  CommandGroup,
  CommandInput,
  CommandItem,
  CommandList,
} from '@/components/ui/command';
import { Field, FieldDescription, FieldError, FieldGroup, FieldLabel } from '@/components/ui/field';
import { Input } from '@/components/ui/input';
import { NativeSelect, NativeSelectOption } from '@/components/ui/native-select';
import { Popover, PopoverContent, PopoverTrigger } from '@/components/ui/popover';
import { Spinner } from '@/components/ui/spinner';
import { Textarea } from '@/components/ui/textarea';
import type { EventDetail, EventRequest } from '@/lib/types';
import { ApiError, errorMessage } from '@/lib/api';
import { EVENT_FORMATS, eventFormatLabel, isKeyOf } from '@/lib/labels';
import { fromZonedInputValue, toZonedInputValue } from '@/lib/datetime';

const TIMEZONES = Intl.supportedValuesOf('timeZone');

function guessTz(): string {
  return Intl.DateTimeFormat().resolvedOptions().timeZone || 'UTC';
}

const DEFAULT_EVENT_CAPACITY = 100;

/** Create and edit form that calls onSubmit with a validated EventRequest and shows a failed save's message and field errors. */
export function EventForm({
  initial,
  submitLabel,
  onSubmit,
  onCancel,
  readOnly = false,
}: {
  initial?: EventDetail;
  submitLabel: string;
  onSubmit: (body: EventRequest) => Promise<void>;
  onCancel?: () => void;
  readOnly?: boolean;
}) {
  const tz = initial?.timezone ?? guessTz();
  const [form, setForm] = useState({
    title: initial?.title ?? '',
    description: initial?.description ?? '',
    eventFormat: initial?.eventFormat ?? 'IN_PERSON',
    category: initial?.category ?? '',
    bannerImageUrl: initial?.bannerImageUrl ?? '',
    venueName: initial?.venueName ?? '',
    venueCity: initial?.venueCity ?? '',
    venueAddress: initial?.venueAddress ?? '',
    timezone: tz,
    startsAt: toZonedInputValue(initial?.startsAt, tz),
    endsAt: toZonedInputValue(initial?.endsAt, tz),
    capacity: initial?.capacity ? String(initial.capacity) : String(DEFAULT_EVENT_CAPACITY),
  });
  const [errors, setErrors] = useState<Record<string, string>>({});
  const [serverErrors, setServerErrors] = useState<Record<string, string>>({});
  const [busy, setBusy] = useState(false);
  const [tzOpen, setTzOpen] = useState(false);

  type Form = typeof form;
  const set = <K extends keyof Form>(k: K, v: Form[K]) => setForm((p) => ({ ...p, [k]: v }));

  const validate = (): EventRequest | null => {
    const e: Record<string, string> = {};

    if (!form.title.trim()) {
      e.title = 'Title is required.';
    }

    if (!form.description.trim()) {
      e.description = 'Description is required.';
    }

    if (!form.category.trim()) {
      e.category = 'Category is required.';
    }

    if (!form.venueName.trim()) {
      e.venueName = 'Venue name is required.';
    }

    if (!form.venueCity.trim()) {
      e.venueCity = 'City is required.';
    }

    if (!form.venueAddress.trim()) {
      e.venueAddress = 'Address is required.';
    }

    if (!form.timezone) {
      e.timezone = 'Timezone is required.';
    }

    if (!form.startsAt) {
      e.startsAt = 'Start time is required.';
    }

    if (!form.endsAt) {
      e.endsAt = 'End time is required.';
    }

    if (form.startsAt && form.endsAt && new Date(form.endsAt) <= new Date(form.startsAt)) {
      e.endsAt = 'End must be after start.';
    }

    const capacity = Number(form.capacity);

    if (!Number.isInteger(capacity) || capacity < 1) {
      e.capacity = 'Capacity must be at least 1.';
    }

    setErrors(e);

    if (Object.keys(e).length > 0) {
      return null;
    }

    return {
      title: form.title.trim(),
      description: form.description.trim(),
      eventFormat: form.eventFormat,
      category: form.category.trim(),
      bannerImageUrl: form.bannerImageUrl.trim() || null,
      venueName: form.venueName.trim(),
      venueCity: form.venueCity.trim(),
      venueAddress: form.venueAddress.trim(),
      timezone: form.timezone,
      startsAt: fromZonedInputValue(form.startsAt, form.timezone),
      endsAt: fromZonedInputValue(form.endsAt, form.timezone),
      capacity,
    };
  };

  const submit = async (ev: FormEvent) => {
    ev.preventDefault();
    const body = validate();

    if (!body) {
      return;
    }

    setBusy(true);
    setServerErrors({});

    try {
      await onSubmit(body);
    } catch (err) {
      toast.error(errorMessage(err, 'Could not save the event.'));

      if (err instanceof ApiError && err.fields) {
        setServerErrors(err.fields);
      }
    } finally {
      setBusy(false);
    }
  };

  const err = (k: string) => errors[k] ?? serverErrors[k];

  // Labelled, validated field: the `name` is both the input id and the error key.
  const field = (name: keyof Form, label: string, control: ReactNode, hint?: string) => (
    <Field data-invalid={!!err(name)}>
      <FieldLabel htmlFor={name}>{label}</FieldLabel>
      {control}
      {hint ? <FieldDescription>{hint}</FieldDescription> : null}
      <FieldError>{err(name)}</FieldError>
    </Field>
  );
  const text = (name: Exclude<keyof Form, 'eventFormat'>, placeholder?: string) => (
    <Input
      id={name}
      value={form[name]}
      onChange={(e) => set(name, e.target.value)}
      placeholder={placeholder}
      aria-invalid={!!err(name)}
    />
  );

  return (
    <form onSubmit={(e) => void submit(e)} className="flex flex-col gap-6">
      <fieldset disabled={readOnly} className="flex flex-col gap-6">
        <Card>
          <CardHeader>
            <CardTitle>Basics</CardTitle>
          </CardHeader>
          <CardContent>
            <FieldGroup>
              {field('title', 'Event title', text('title', 'qeue Launch Night'))}
              {field(
                'description',
                'Description',
                <Textarea
                  id="description"
                  rows={5}
                  value={form.description}
                  onChange={(e) => set('description', e.target.value)}
                  placeholder="Tell attendees what to expect…"
                  aria-invalid={!!err('description')}
                />,
              )}
              <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
                {field(
                  'eventFormat',
                  'Format',
                  <NativeSelect
                    id="eventFormat"
                    value={form.eventFormat}
                    onChange={(e) => isKeyOf(eventFormatLabel, e.target.value) && set('eventFormat', e.target.value)}
                  >
                    {EVENT_FORMATS.map((f) => (
                      <NativeSelectOption key={f} value={f}>
                        {eventFormatLabel[f]}
                      </NativeSelectOption>
                    ))}
                  </NativeSelect>,
                )}
                {field('category', 'Category', text('category', 'Product, Music, Tech…'))}
              </div>
              {field(
                'bannerImageUrl',
                'Banner image URL',
                text('bannerImageUrl', 'https://…'),
                'Optional. Leave blank for a generated cover.',
              )}
            </FieldGroup>
          </CardContent>
        </Card>

        <Card>
          <CardHeader>
            <CardTitle>Schedule and capacity</CardTitle>
          </CardHeader>
          <CardContent>
            <FieldGroup>
              <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
                {field(
                  'startsAt',
                  'Starts at',
                  <Input
                    id="startsAt"
                    type="datetime-local"
                    value={form.startsAt}
                    onChange={(e) => set('startsAt', e.target.value)}
                    aria-invalid={!!err('startsAt')}
                  />,
                )}
                {field(
                  'endsAt',
                  'Ends at',
                  <Input
                    id="endsAt"
                    type="datetime-local"
                    value={form.endsAt}
                    onChange={(e) => set('endsAt', e.target.value)}
                    aria-invalid={!!err('endsAt')}
                  />,
                )}
                {field(
                  'timezone',
                  'Timezone',
                  <Popover open={tzOpen} onOpenChange={setTzOpen}>
                    <PopoverTrigger
                      render={
                        <Button
                          id="timezone"
                          variant="outline"
                          role="combobox"
                          aria-expanded={tzOpen}
                          aria-invalid={!!err('timezone')}
                          className="w-full justify-between font-normal"
                        />
                      }
                    >
                      {form.timezone || 'Select a timezone'}
                      <ChevronsUpDown data-icon="inline-end" className="text-muted-foreground" />
                    </PopoverTrigger>
                    <PopoverContent align="start" className="w-(--anchor-width) p-0">
                      <Command>
                        <CommandInput placeholder="Search timezones…" />
                        <CommandList>
                          <CommandEmpty>No timezone found.</CommandEmpty>
                          <CommandGroup>
                            {TIMEZONES.map((zone) => (
                              <CommandItem
                                key={zone}
                                value={zone}
                                data-checked={zone === form.timezone}
                                onSelect={(value) => {
                                  set('timezone', value);
                                  setTzOpen(false);
                                }}
                              >
                                {zone}
                                <Check className={zone === form.timezone ? 'ml-auto' : 'ml-auto opacity-0'} />
                              </CommandItem>
                            ))}
                          </CommandGroup>
                        </CommandList>
                      </Command>
                    </PopoverContent>
                  </Popover>,
                )}
                {field(
                  'capacity',
                  'Capacity',
                  <Input
                    id="capacity"
                    type="number"
                    min={1}
                    value={form.capacity}
                    onChange={(e) => set('capacity', e.target.value)}
                    aria-invalid={!!err('capacity')}
                  />,
                )}
              </div>
            </FieldGroup>
          </CardContent>
        </Card>

        <Card>
          <CardHeader>
            <CardTitle>Venue</CardTitle>
          </CardHeader>
          <CardContent>
            <FieldGroup>
              {field('venueName', 'Venue name', text('venueName', 'Community Hall'))}
              <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
                {field('venueAddress', 'Address', text('venueAddress', '1 Water Street'))}
                {field('venueCity', 'City', text('venueCity', 'Halifax'))}
              </div>
              {form.eventFormat === 'ONLINE' ? (
                <FieldDescription>
                  For online events, venue fields are still stored. Use them for the platform name or a note.
                </FieldDescription>
              ) : null}
            </FieldGroup>
          </CardContent>
        </Card>
      </fieldset>

      {readOnly ? null : (
        <div className="flex items-center justify-end gap-2">
          {onCancel ? (
            <Button type="button" variant="ghost" onClick={onCancel} disabled={busy}>
              Cancel
            </Button>
          ) : null}
          <Button type="submit" disabled={busy}>
            {busy ? <Spinner data-icon="inline-start" aria-hidden /> : null}
            {submitLabel}
          </Button>
        </div>
      )}
    </form>
  );
}
