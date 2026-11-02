import type { WidgetLabels, WidgetSalat } from '@/utils/widget-labels';

export interface WidgetDataPayload {
  city: string;
  hijriDate: string;
  suhoor: string;
  iftar: string;
  labels: WidgetLabels;
  salats: WidgetSalat[];
  tomorrowFajr: WidgetSalat;
  transitionTimestamps: number[];
}

export interface WidgetBridgePlugin {
  updateWidgetData(options: { data: string }): Promise<void>;
}
