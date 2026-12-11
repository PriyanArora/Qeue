import type { Speaker } from '@/lib/types';
import { SpeakerAvatar } from '@/components/SpeakerAvatar';
import { Item, ItemContent, ItemDescription, ItemMedia, ItemTitle } from '@/components/ui/item';

export function SpeakerCard({ speaker }: { speaker: Speaker }) {
  return (
    <Item variant="outline" className="items-start">
      <ItemMedia>
        <SpeakerAvatar speaker={speaker} />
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
