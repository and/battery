import {NativeModules, Platform} from 'react-native';
import {
  isPreviewPlaying,
  previewAlarm,
  previewFullChargeAlarm,
  stopPreviewAlarm,
} from '../src/services/AlarmService';

test('switching previews gives the new alarm its full three seconds', () => {
  jest.useFakeTimers();
  const originalOS = Platform.OS;
  const settings = NativeModules.NativeSettings;
  Platform.OS = 'android';
  NativeModules.NativeSettings = {
    previewAlarm: jest.fn(),
    previewFullChargeAlarm: jest.fn(),
    stopPreviewAlarm: jest.fn(),
  };
  try {
    previewAlarm();
    jest.advanceTimersByTime(2000);
    previewFullChargeAlarm();
    expect(
      NativeModules.NativeSettings.previewFullChargeAlarm,
    ).toHaveBeenCalledTimes(1);
    jest.advanceTimersByTime(1000);
    expect(isPreviewPlaying()).toBe(true);
    jest.advanceTimersByTime(2000);
    expect(isPreviewPlaying()).toBe(false);
  } finally {
    stopPreviewAlarm();
    NativeModules.NativeSettings = settings;
    Platform.OS = originalOS;
    jest.useRealTimers();
  }
});
