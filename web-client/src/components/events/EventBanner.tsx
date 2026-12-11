import { cn } from 'cn';

/** Event banner image, or a flat muted placeholder showing the title. */
export function EventBanner({
  event,
  className,
}: {
  event: { title: string; bannerImageUrl?: string | null };
  className?: string;
}) {
  if (event.bannerImageUrl) {
    return (
      <img
        src={event.bannerImageUrl}
        alt=""
        loading="lazy"
        className={cn('size-full object-cover', className)}
      />
    );
  }

  return (
    <div
      className={cn(
        'flex size-full items-center justify-center bg-muted px-6 text-center text-lg font-semibold tracking-tight text-muted-foreground',
        className,
      )}
    >
      {event.title}
    </div>
  );
}
