import { Card, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';

/** One headline number with its label, as the organizer dashboard, overview and analytics show them. */
export function StatCard({ label, value }: { label: string; value: number | string }) {
  return (
    <Card size="sm">
      <CardHeader>
        <CardDescription>{label}</CardDescription>
        <CardTitle className="tabular-nums">{value}</CardTitle>
      </CardHeader>
    </Card>
  );
}
