import { adjustTime } from '@/utils/time-utils';

export interface WidgetLabels {
  suhoor: string;
  iftar: string;
  jamaahTime: string;
  startsAt: string;
  endsAt: string;
  jamaah: string;
  current: string;
  next: string;
  between: string;
  waiting: string;
  noFixedSalat: string;
}

/** Raw "HH:MM" 24h times as produced by the local prayer-times service. */
export interface WidgetRawTimes {
  Fajr: string;
  Shuruq: string;
  Dhuhr: string;
  Asr: string;
  Ghurub: string;
  Maghrib: string;
  Isha: string;
}

/** One salat period in the widget payload: raw times for clock math,
 *  display strings pre-formatted (12h/24h + local digits) for rendering. */
export interface WidgetSalat {
  id: string;
  name: string;
  start: string;
  end: string;
  jamaah?: string;
  startDisplay: string;
  endDisplay: string;
  jamaahDisplay?: string;
}

const SALAT_IDS = ['fajr', 'dhuhr', 'asr', 'maghrib', 'isha'] as const;

const RAW_TIME_KEYS: Record<(typeof SALAT_IDS)[number], [keyof WidgetRawTimes, keyof WidgetRawTimes]> = {
  fajr: ['Fajr', 'Shuruq'],
  dhuhr: ['Dhuhr', 'Asr'],
  asr: ['Asr', 'Ghurub'],
  maghrib: ['Maghrib', 'Isha'],
  isha: ['Isha', 'Fajr'], // wraps midnight: ends at tomorrow's Fajr
};

/**
 * Resolve the widget's user-facing labels through the app's translation
 * function. Reuses existing app strings where the wording matches; the
 * short `widget.*` keys carry the compact badge/header labels.
 */
export function getWidgetLabels(t: (key: string) => string): WidgetLabels {
  return {
    suhoor: t('widget.suhoor'),
    iftar: t('widget.iftar'),
    jamaahTime: t('settings.jamaahTimeLabel'),
    startsAt: t('salatTimes.start'),
    endsAt: t('salatTimes.end'),
    jamaah: t('salatTimes.jamaah'),
    current: t('widget.current'),
    next: t('widget.next'),
    between: t('widget.between'),
    waiting: t('widget.waiting'),
    noFixedSalat: t('widget.noFixedSalat'),
  };
}

/** Raw per-salat periods + formatted display strings; jamaah omitted when unset.
 *  End displays follow the app table: a period ends one minute BEFORE the
 *  next salat starts, so the widget's End column matches the app exactly. */
export function buildSalats(
  rawTimes: WidgetRawTimes,
  jamaahTimes: Record<string, string | undefined> | undefined,
  getSalatName: (id: string) => string,
  fmt: (t?: string) => string,
): WidgetSalat[] {
  return SALAT_IDS.map((id) => {
    const [startKey, endKey] = RAW_TIME_KEYS[id];
    const start = rawTimes[startKey];
    const end = rawTimes[endKey];
    const jamaahRaw = jamaahTimes?.[id.charAt(0).toUpperCase() + id.slice(1)];
    const jamaah = jamaahRaw && jamaahRaw.trim() !== '' ? jamaahRaw : undefined;
    const salat: WidgetSalat = {
      id,
      name: getSalatName(id),
      start,
      end,
      startDisplay: fmt(start),
      endDisplay: fmt(adjustTime(end, -1)),
    };
    if (jamaah !== undefined) {
      salat.jamaah = jamaah;
      salat.jamaahDisplay = fmt(jamaah);
    }
    return salat;
  });
}

/** Tomorrow's Fajr period, for post-midnight rollover and the isha wrap. */
export function buildTomorrowFajr(
  rawTimes: WidgetRawTimes,
  getSalatName: (id: string) => string,
  fmt: (t?: string) => string,
): WidgetSalat {
  const start = rawTimes.Fajr;
  const end = rawTimes.Shuruq;
  return {
    id: 'fajr',
    name: getSalatName('fajr'),
    start,
    end,
    startDisplay: fmt(start),
    endDisplay: fmt(adjustTime(end, -1)),
  };
}
