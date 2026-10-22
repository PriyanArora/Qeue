import { initials } from '../../lib/format';
import type { Speaker } from '../../lib/types';
import { Avatar, AvatarFallback, AvatarImage } from '@/components/ui/avatar';
import { Item, ItemContent, ItemDescription, ItemMedia, ItemTitle } from '@/components/ui/item';

export function SpeakerCard({ speaker }: { speaker: Speaker }) {
  return (
    <Item variant="outline" className="items-start">
      <ItemMedia>
        <Avatar size="lg">
          {speaker.photoUrl ? <AvatarImage src={speaker.photoUrl} alt="" /> : null}
          <AvatarFallback>{initials(speaker.name)}</AvatarFallback>
        </Avatar>
      </ItemMedia>
      <ItemContent>
        <ItemTitle>{speaker.name}</ItemTitle>
        <ItemDescription>
          {speaker.title}
          {speaker.organization ? ` · ${speaker.organization}` : ''}
        </ItemDescription>
        {speaker.bio ? <ItemDescription className="line-clamp-3">{speaker.bio}</ItemDescription> : null}
      </ItemContent>
    </Item>
  );
}
