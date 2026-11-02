import { registerPlugin } from '@capacitor/core';
import type { WidgetBridgePlugin } from './definitions';

const WidgetBridge = registerPlugin<WidgetBridgePlugin>('WidgetBridge', {
  web: () => ({
    updateWidgetData: async () => {
      // No-op on web
    },
  }),
});

export * from './definitions';
export { WidgetBridge };
