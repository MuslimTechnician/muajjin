import type { WidgetLabels, WidgetSalat } from '@/utils/widget-labels';

/** Inputs the native side needs to recompute times on its own. */
export interface WidgetComputeSnapshot {
  latitude: number;
  longitude: number;
  /** App calculation-method id (1 Karachi, 4 UmmAlQura, …) */
  method: number;
  /** 0 = Shafi'i (default), 1 = Hanafi */
  madhab: number;
}

/** Display preferences so native formatting matches the app exactly. */
export interface WidgetDisplaySnapshot {
  /** Resolved time format ('system' resolved to 12h/24h before pushing). */
  timeFormat: '12h' | '24h';
  amLabel: string;
  pmLabel: string;
  /** Bangla digits for numerals when true. */
  bnDigits: boolean;
  suhoorAdjustment: number;
  iftarAdjustment: number;
}

export interface WidgetDataPayload {
  city: string;
  hijriDate: string;
  suhoor: string;
  iftar: string;
  labels: WidgetLabels;
  salats: WidgetSalat[];
  tomorrowFajr: WidgetSalat;
  transitionTimestamps: number[];
  compute?: WidgetComputeSnapshot;
  display?: WidgetDisplaySnapshot;
}

export interface WidgetBridgePlugin {
  updateWidgetData(options: { data: string }): Promise<void>;
  canScheduleExactAlarms(): Promise<{ granted: boolean }>;
  requestExactAlarmPermission(): Promise<void>;
}
