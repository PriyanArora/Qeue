import { cn } from '@/lib/utils';

/** Event banner image, or a flat muted placeholder showing the title. */
export function EventBanner({
  event,
  className,
  rounded = 'rounded-lg',
}: {
  event: { title: string; bannerImageUrl?: string | null };
  className?: string;
  rounded?: string;
}) {
  if (event.bannerImageUrl) {
    return (
      <img
        src={event.bannerImageUrl}
        alt={event.title}
        loading="lazy"
        className={cn('h-full w-full object-cover', rounded, className)}
      />
    );
  }
  return (
    <div
      className={cn(
        'flex h-full w-full items-center justify-center bg-muted px-6 text-center text-lg font-semibold tracking-tight text-muted-foreground',
        rounded,
        className,
      )}
    >
      {event.title}
    </div>
  );
}
