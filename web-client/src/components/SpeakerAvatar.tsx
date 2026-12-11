import { Avatar, AvatarFallback, AvatarImage } from '@/components/ui/avatar';
import { initials } from '@/lib/labels';
import type { Speaker } from '@/lib/types';

/** A speaker's photo, fetched without a referrer since organizers pick its host, or their initials. */
export function SpeakerAvatar({ speaker }: { speaker: Pick<Speaker, 'name' | 'photoUrl'> }) {
  return (
    <Avatar size="lg">
      {speaker.photoUrl ? <AvatarImage src={speaker.photoUrl} alt="" referrerPolicy="no-referrer" /> : null}
      <AvatarFallback>{initials(speaker.name)}</AvatarFallback>
    </Avatar>
  );
}
