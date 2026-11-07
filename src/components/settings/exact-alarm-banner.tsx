import { Button } from '@/components/ui/button';
import { Card } from '@/components/ui/card';
import { useTranslation } from '@/contexts/translation-context';
import { WidgetBridge } from '@/plugins/widget-bridge';
import { Capacitor } from '@capacitor/core';
import { AlarmClockOff } from 'lucide-react';
import { type FC, useEffect, useState } from 'react';

/**
 * Shown only on Android when the OS denies exact alarms (default on
 * Android 14+). Exact alarms keep the widget on true prayer transitions;
 * without them the system may defer updates under Doze.
 */
export const ExactAlarmBanner: FC = () => {
  const { t } = useTranslation();
  const [denied, setDenied] = useState(false);

  useEffect(() => {
    if (!Capacitor.isNativePlatform() || Capacitor.getPlatform() !== 'android') {
      return;
    }
    let disposed = false;
    const check = () => {
      WidgetBridge.canScheduleExactAlarms()
        .then((r) => {
          if (!disposed) setDenied(!r.granted);
        })
        .catch(() => {});
    };
    check();
    // Re-check when returning from the system settings screen.
    const onVisible = () => {
      if (document.visibilityState === 'visible') check();
    };
    document.addEventListener('visibilitychange', onVisible);
    return () => {
      disposed = true;
      document.removeEventListener('visibilitychange', onVisible);
    };
  }, []);

  if (!denied) return null;

  const allow = () => {
    void WidgetBridge.requestExactAlarmPermission().catch(() => {});
  };

  return (
    <Card className="border-amber-500/40 bg-amber-500/10 p-4">
      <div className="flex items-start gap-3">
        <AlarmClockOff className="mt-0.5 h-5 w-5 shrink-0 text-amber-500" />
        <div className="space-y-2">
          <p className="font-semibold">{t('widget.exactAlarmTitle')}</p>
          <p className="text-sm text-muted-foreground">
            {t('widget.exactAlarmDesc')}
          </p>
          <Button size="sm" variant="outline" onClick={allow}>
            {t('widget.exactAlarmAllow')}
          </Button>
        </div>
      </div>
    </Card>
  );
};
