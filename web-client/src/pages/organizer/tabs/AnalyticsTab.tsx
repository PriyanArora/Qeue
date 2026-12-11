import { useQuery } from '@tanstack/react-query';
import { errorMessage } from '@/lib/api';
import { eventQueries } from '@/pages/organizer/eventQueries';
import { useEventContext } from '@/pages/organizer/eventContext';
import { PageLoading } from '@/components/layout/Page';
import { Alert, AlertAction, AlertTitle } from '@/components/ui/alert';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/components/ui/card';
import { Empty, EmptyDescription, EmptyHeader, EmptyTitle } from '@/components/ui/empty';
import { Progress, ProgressLabel, ProgressValue } from '@/components/ui/progress';

export function AnalyticsTab() {
  const { event } = useEventContext();
  const { data, isPending, error, refetch } = useQuery(eventQueries(event.id).analytics);

  if (isPending) {
    return <PageLoading />;
  }

  if (error || !data) {
    return (
      <Alert variant="destructive">
        <AlertTitle>{errorMessage(error, 'Could not load analytics.')}</AlertTitle>
        <AlertAction>
          <Button size="xs" variant="outline" onClick={() => void refetch()}>Retry</Button>
        </AlertAction>
      </Alert>
    );
  }

  const fillPct = data.capacity > 0 ? Math.min(100, Math.round((data.confirmedRegistrations / data.capacity) * 100)) : 0;
  const checkInPct = data.confirmedRegistrations > 0 ? Math.round((data.checkIns / data.confirmedRegistrations) * 100) : 0;
  const maxType = Math.max(1, ...data.registrationTypeBreakdown.map((t) => t.confirmedCount));

  const stats = [
    { label: 'Capacity', value: data.capacity },
    { label: 'Confirmed', value: data.confirmedRegistrations },
    { label: 'Available seats', value: data.availableSeats },
    { label: 'Checked in', value: data.checkIns },
    { label: 'No-shows', value: data.noShows },
    { label: 'Cancelled', value: data.cancelledRegistrations },
  ];

  return (
    <div className="flex flex-col gap-6">
      <div>
        <h2 className="text-lg font-semibold tracking-tight">Analytics</h2>
        <p className="text-sm text-muted-foreground">Live registration and attendance metrics for this event.</p>
      </div>

      <div className="grid grid-cols-2 gap-4 lg:grid-cols-3">
        {stats.map((s) => (
          <Card key={s.label} size="sm">
            <CardHeader>
              <CardDescription>{s.label}</CardDescription>
              <CardTitle className="tabular-nums">{s.value}</CardTitle>
            </CardHeader>
          </Card>
        ))}
      </div>

      <div className="grid grid-cols-1 gap-6 lg:grid-cols-2">
        <Card>
          <CardHeader>
            <CardTitle>Attendance</CardTitle>
            <CardDescription>Seats filled and attendees checked in.</CardDescription>
          </CardHeader>
          <CardContent className="flex flex-col gap-6">
            <Progress value={fillPct}>
              <ProgressLabel>Capacity utilization</ProgressLabel>
              <ProgressValue />
              <p className="w-full text-xs text-muted-foreground">
                {data.confirmedRegistrations} of {data.capacity} seats confirmed · {data.availableSeats} left
              </p>
            </Progress>
            <Progress value={checkInPct}>
              <ProgressLabel>Check-in rate</ProgressLabel>
              <ProgressValue />
              <p className="w-full text-xs text-muted-foreground">
                {data.checkIns} of {data.confirmedRegistrations} confirmed attendees · {data.noShows} no-shows
              </p>
            </Progress>
          </CardContent>
        </Card>

        <Card>
          <CardHeader>
            <CardTitle>Registration types</CardTitle>
            <CardDescription>Confirmed registrations by type.</CardDescription>
          </CardHeader>
          <CardContent>
            {data.registrationTypeBreakdown.length === 0 ? (
              <Empty>
                <EmptyHeader>
                  <EmptyTitle>No type breakdown</EmptyTitle>
                  <EmptyDescription>
                    This event doesn't use registration types, or has no confirmed registrations yet.
                  </EmptyDescription>
                </EmptyHeader>
              </Empty>
            ) : (
              <div className="flex flex-col gap-4">
                {data.registrationTypeBreakdown.map((t) => (
                  <Progress key={t.registrationTypeName} value={Math.round((t.confirmedCount / maxType) * 100)}>
                    <ProgressLabel>{t.registrationTypeName}</ProgressLabel>
                    <span className="ml-auto text-sm tabular-nums text-muted-foreground">{t.confirmedCount}</span>
                  </Progress>
                ))}
              </div>
            )}
          </CardContent>
        </Card>
      </div>
    </div>
  );
}
