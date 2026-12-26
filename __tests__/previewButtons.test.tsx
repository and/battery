import React from 'react';
import {NativeModules} from 'react-native';
import {act, create, ReactTestRenderer} from 'react-test-renderer';
import {BatteryHandle} from '../src/screens/BatteryHandle';
import {setFullChargeAlertEnabled} from '../src/storage/settings';
import HomeScreen from '../src/screens/HomeScreen';

jest.mock('react-native-safe-area-context', () => ({
  useSafeAreaInsets: () => ({top: 0, bottom: 0, left: 0, right: 0}),
}));
jest.mock('../src/hooks/useBatteryStatus', () => ({
  useBatteryStatus: () => ({level: 100, isCharging: true, isFull: true}),
}));

test('both preview buttons are disabled until a full-charge alarm stops', async () => {
  jest.useFakeTimers();
  const original = NativeModules.NativeSettings;
  const isAlarmActive = jest.fn().mockResolvedValue(true);
  NativeModules.NativeSettings = {isAlarmActive};
  let screen: ReactTestRenderer;
  try {
    await act(async () => {
      screen = create(<HomeScreen />);
    });
    const disabled = () =>
      ['Preview low battery alarm', 'Preview full charge alarm'].map(
        accessibilityLabel =>
          screen.root.findByProps({accessibilityLabel}).props.accessibilityState
            .disabled,
      );
    expect(disabled()).toEqual([true, true]);
    isAlarmActive.mockResolvedValue(false);
    await act(async () => {
      jest.advanceTimersByTime(2000);
    });
    expect(disabled()).toEqual([false, false]);
  } finally {
    act(() => screen?.unmount());
    NativeModules.NativeSettings = original;
    jest.useRealTimers();
  }
});

test('the unplug alert hides both sliders until the alarm stops', async () => {
  jest.useFakeTimers();
  const original = NativeModules.NativeSettings;
  const isAlarmActive = jest.fn().mockResolvedValue(true);
  NativeModules.NativeSettings = {
    isAlarmActive,
    alarmDetails: async () => ({full: true, reached: Date.now()}),
  };
  let screen!: ReactTestRenderer;
  try {
    await setFullChargeAlertEnabled(true, false);
    await act(async () => {
      screen = create(<HomeScreen />);
    });
    expect(screen.root.findByProps({children: 'Unplug it'})).toBeTruthy();
    expect(screen.root.findAllByType(BatteryHandle)).toHaveLength(0);
    isAlarmActive.mockResolvedValue(false);
    await act(async () => {
      jest.advanceTimersByTime(2000);
    });
    expect(screen.root.findAllByType(BatteryHandle)).toHaveLength(2);
  } finally {
    act(() => screen?.unmount());
    NativeModules.NativeSettings = original;
    jest.useRealTimers();
    await setFullChargeAlertEnabled(false, false);
  }
});
