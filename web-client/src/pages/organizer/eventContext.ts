import { useOutletContext } from 'react-router-dom';
import type { EventDetail } from '../../lib/types';

interface EventContext {
  event: EventDetail;
  reload: () => void;
}

// Kept apart from EventManageLayout so the tabs don't import the lazy layout chunk.
export function useEventContext() {
  return useOutletContext<EventContext>();
}
