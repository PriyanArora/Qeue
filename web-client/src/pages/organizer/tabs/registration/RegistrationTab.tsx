import { QuestionsSection } from '@/pages/organizer/tabs/registration/QuestionsSection';
import { TypesSection } from '@/pages/organizer/tabs/registration/TypesSection';

export function RegistrationTab() {
  return (
    <div className="flex flex-col gap-12">
      <TypesSection />
      <QuestionsSection />
    </div>
  );
}
