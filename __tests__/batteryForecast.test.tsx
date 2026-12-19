import React from 'react';
import {NativeModules, Platform, Text} from 'react-native';
import {act, create, ReactTestRenderer} from 'react-test-renderer';
import DeviceInfo from 'react-native-device-info';
import HomeScreen from '../src/screens/HomeScreen';

jest.mock('react-native-safe-area-context', () => ({
  useSafeAreaInsets: () => ({top: 0, bottom: 0, left: 0, right: 0}),
}));
jest.mock('../src/services/BatteryMonitor', () => ({
  syncNativeSettings: jest.fn(),
  forceCheck: jest.fn(),
  fetchAlertingState: () => false,
  fetchSnoozedState: () => false,
}));

test.each(['live', 'learning', 'charging'])(
  'shows battery life while %s',
  async mode => {
    const charging = mode === 'charging';
    jest.mocked(DeviceInfo.getPowerState).mockResolvedValue({
      batteryLevel: 0.5,
      batteryState: charging ? 'charging' : 'unplugged',
      lowPowerMode: false,
    });
    jest.useFakeTimers();
    const original = NativeModules.NativeSettings;
    const optimization = NativeModules.BatteryOptimization;
    const os = Platform.OS;
    Object.assign(Platform, {OS: 'android'});
    const setEarlyWarning = jest.fn();
    NativeModules.NativeSettings = {
      getBatteryForecast: jest.fn(async () =>
        mode === 'learning'
          ? null
          : {
              previous: charging,
              level: 50,
              range: 'About 4 hr to 6 hr left',
              until: charging ? null : 'Until around 9 PM',
              notice: charging ? null : 'Draining 3× faster than earlier',
            },
      ),
      getEarlyWarning: async () => false,
      chargeMinutes: async () => 50,
      getChargeTarget: async () => 80,
      setFullChargeAlertEnabled: jest.fn(),
      setEarlyWarning,
    };
    NativeModules.BatteryOptimization = {
      isIgnoringBatteryOptimizations: () => true,
    };
    let screen: ReactTestRenderer;
    try {
      await act(async () => {
        screen = create(<HomeScreen />);
      });
      const labels = screen!.root
        .findAllByType(Text)
        .map(t => t.props.children);
      expect(
        NativeModules.NativeSettings.getBatteryForecast,
      ).toHaveBeenCalledWith(50, !charging);
      if (mode === 'learning') {
        expect(labels).toContain('Estimating battery life from recent use…');
        return;
      }
      expect(labels).toContain('About 4 hr to 6 hr left');
      if (charging) {
        expect(labels).toContain('If unplugged now, based on previous use');
        expect(labels).toContain('100% in about 50 minutes');
        const charge = screen!.root.findByProps({
          accessibilityRole: 'switch',
          accessibilityLabel: 'Full charge alarm',
        });
        await act(async () => {
          await charge.props.onPress();
        });
        expect(
          screen!.root.findAllByType(Text).map(t => t.props.children),
        ).toContain('80% in about 30 minutes');
        return;
      }
      expect(labels).toContain('Until around 9 PM');
      expect(labels).toContain('Draining 3× faster than earlier');
      const toggle = screen!.root.findByProps({
        accessibilityRole: 'switch',
        accessibilityLabel: 'Early warning',
      });
      expect(toggle.props.accessibilityState.checked).toBe(false);
      act(() => toggle.props.onPress());
      expect(toggle.props.accessibilityState.checked).toBe(true);
      expect(setEarlyWarning).toHaveBeenCalledWith(true);
    } finally {
      act(() => screen?.unmount());
      Object.assign(Platform, {OS: os});
      NativeModules.NativeSettings = original;
      NativeModules.BatteryOptimization = optimization;
      jest.useRealTimers();
    }
  },
);
