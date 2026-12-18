import { useEffect, useRef } from 'react';
import { Capacitor } from '@capacitor/core';
import { App } from '@capacitor/app';
import { useApp } from '@/contexts/app-context';
import { useTranslation } from '@/contexts/translation-context';
import { calculatePrayerTimesLocally } from '@/services/prayer-times-local';
import { calculateHijriDate } from '@/utils/hijri-utils';
import { getWidgetLabels, buildSalats, buildTomorrowFajr } from '@/utils/widget-labels';
import {
  formatTime,
  adjustTime,
  resolveTimeFormat,
  toLocalDigits,
  setActiveLanguage,
} from '@/utils/time-utils';
import { WidgetBridge } from '@/plugins/widget-bridge';

export function useWidgetSync() {
  const { settings } = useApp();
  const { t, getSalatName, activeTranslation } = useTranslation();
  const lastSyncPayloadRef = useRef<string>('');

  useEffect(() => {
    // Only execute on native Android platforms
    if (!Capacitor.isNativePlatform() || Capacitor.getPlatform() !== 'android') {
      return;
    }

    const syncToWidget = async () => {
      try {
        // This effect can run before the translation context's own effect
        // flips time-utils' module-level active language (React runs child
        // effects first). Set it here so digits in the payload always match
        // the labels — otherwise switching to Bangla pushes Bangla labels
        // with Latin-digit times until some later settings change.
        setActiveLanguage(activeTranslation?.id || 'en');

        const today = new Date();
        const rawTimes = calculatePrayerTimesLocally(today, settings);

        // Tomorrow's real times: the Isha period ends at tomorrow's Fajr
        // (not today's), keeping the payload identical to what the native
        // recompute produces at the day rollover.
        const tomorrowDate = new Date(today);
        tomorrowDate.setDate(tomorrowDate.getDate() + 1);
        const tomorrowTimes = calculatePrayerTimesLocally(tomorrowDate, settings);

        // Calculate Hijri date
        const hijri = calculateHijriDate(
          today,
          settings.hijriAdjustment,
          rawTimes.Maghrib,
          settings.hijriDateChangeAtMaghrib,
        );

        const hijriStr = toLocalDigits(
          `${hijri.day} ${hijri.month.en} ${hijri.year}`,
        );

        // Calculate Suhoor & Iftar times
        const suhoorTime = adjustTime(rawTimes.Fajr, settings.suhoorAdjustment || 0);
        const iftarTime = adjustTime(rawTimes.Maghrib, settings.iftarAdjustment || 0);

        // Format helpers
        const fmt = (t?: string) => (t ? formatTime(t, settings.timeFormat) : '--:--');

        // Raw per-salat periods; the native side derives current/next by clock.
        // End displays follow the app table's convention: a period ends one
        // minute BEFORE the next salat starts (inclusive last minute).
        const salats = buildSalats(rawTimes, settings.jamaahTimes, getSalatName, fmt);
        // Isha wraps midnight: end it at TOMORROW's real Fajr (buildSalats
        // only has today's), matching the native recompute exactly.
        const isha = salats[salats.length - 1];
        isha.end = tomorrowTimes.Fajr;
        isha.endDisplay = fmt(adjustTime(tomorrowTimes.Fajr, -1));
        const tomorrowFajr = buildTomorrowFajr(tomorrowTimes, getSalatName, fmt);
        const labels = getWidgetLabels(t);

        // Compute transition timestamps for AlarmManager
        const transitionTimestamps: number[] = [];
        const timesToTrack = [
          rawTimes.Fajr,
          rawTimes.Shuruq,
          rawTimes.Dhuhr,
          rawTimes.Asr,
          rawTimes.Ghurub,
          rawTimes.Maghrib,
          rawTimes.Isha,
        ];

        timesToTrack.forEach((timeStr) => {
          const [h, m] = timeStr.split(':').map(Number);
          const tDate = new Date(today);
          tDate.setHours(h, m, 0, 0);
          transitionTimestamps.push(tDate.getTime());
        });

        // Add tomorrow's real Fajr
        const tomorrowFajrDate = new Date(today);
        tomorrowFajrDate.setDate(tomorrowFajrDate.getDate() + 1);
        const [fH, fM] = tomorrowTimes.Fajr.split(':').map(Number);
        tomorrowFajrDate.setHours(fH, fM, 0, 0);
        transitionTimestamps.push(tomorrowFajrDate.getTime());

        // Next local midnight: with the hijri date flipping at midnight
        // (not Maghrib) no salat transition may fire until Fajr, leaving a
        // stale hijri header for hours. Mirror the native recompute.
        const nextMidnight = new Date(today);
        nextMidnight.setDate(nextMidnight.getDate() + 1);
        nextMidnight.setHours(0, 0, 0, 0);
        transitionTimestamps.push(nextMidnight.getTime());

        // Sort ascending
        transitionTimestamps.sort((a, b) => a - b);

        const payload = {
          city: settings.city || '',
          hijriDate: hijriStr,
          suhoor: `${labels.suhoor} ${fmt(suhoorTime)}`,
          iftar: `${labels.iftar} ${fmt(iftarTime)}`,
          labels,
          salats,
          tomorrowFajr,
          transitionTimestamps,
          // Snapshots so the native side can recompute times itself at
          // midnight / timezone / clock changes without opening the app.
          compute: {
            latitude: settings.latitude || 21.3891,
            longitude: settings.longitude || 39.8579,
            method: settings.method,
            madhab: settings.madhab,
            hijriAdjustment: settings.hijriAdjustment || 0,
            hijriChangeAtMaghrib: settings.hijriDateChangeAtMaghrib || false,
          },
          display: {
            timeFormat: resolveTimeFormat(settings.timeFormat || 'system'),
            amLabel: t('common.am'),
            pmLabel: t('common.pm'),
            bnDigits: toLocalDigits('0') !== '0',
            suhoorAdjustment: settings.suhoorAdjustment || 0,
            iftarAdjustment: settings.iftarAdjustment || 0,
          },
        };

        const serialized = JSON.stringify(payload);
        if (serialized !== lastSyncPayloadRef.current) {
          // Mark pushed only after the native write succeeds, so a failed
          // write is retried on the next trigger with the same payload.
          await WidgetBridge.updateWidgetData({ data: serialized });
          lastSyncPayloadRef.current = serialized;
        }
      } catch (err) {
        console.error('Failed to sync widget data:', err);
      }
    };

    syncToWidget();

    // Re-sync when the app returns to the foreground (settings/language may
    // have changed, and the day may have rolled over while backgrounded).
    let disposed = false;
    let resumeHandle: import('@capacitor/app').PluginListenerHandle | undefined;
    App.addListener('appStateChange', (state) => {
      if (state.isActive) {
        void syncToWidget();
      }
    }).then((handle) => {
      if (disposed) {
        // Effect already cleaned up while the listener promise was in flight.
        void handle.remove();
        return;
      }
      resumeHandle = handle;
    });

    return () => {
      disposed = true;
      void resumeHandle?.remove();
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps -- activeTranslation?.id covers t/getSalatName identity
  }, [settings, activeTranslation?.id]);
}
