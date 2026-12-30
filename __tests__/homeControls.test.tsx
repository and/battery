import React from 'react';
import { NativeModules, Platform, Text } from 'react-native';
import { act, create, ReactTestRenderer } from 'react-test-renderer';
import HomeScreen from '../src/screens/HomeScreen';
import Settings from '../src/screens/Settings';
import { getMonitoringEnabled } from '../src/storage/settings';

jest.mock('react-native-safe-area-context', () => ({
  useSafeAreaInsets: () => ({ top: 0, bottom: 0, left: 0, right: 0 }),
}));
jest.mock('../src/hooks/useBatteryStatus', () => ({
  useBatteryStatus: () => ({ level: 15, isCharging: false, isFull: false }),
}));

let mockAlerting = false;
jest.mock('../src/services/BatteryMonitor', () => ({
  ...jest.requireActual('../src/services/BatteryMonitor'),
  fetchAlertingState: async () => mockAlerting,
}));

const originalOS = Platform.OS;
const originalNative = NativeModules.NativeSettings;
let screen: ReactTestRenderer;

async function open(native: Record<string, unknown>) {
  Platform.OS = 'android';
  NativeModules.NativeSettings = native;
  await act(async () => {
    screen = create(<HomeScreen />);
  });
}
const texts = () =>
  screen.root.findAllByType(Text).map(t => [t.props.children].flat().join(''));
const snoozedNote = () => texts().includes('Alarms snoozed');
const press = (label: string) =>
  act(async () => {
    screen.root
      .findAll(
        n =>
          n.props.accessibilityRole === 'button' &&
          typeof n.props.onPress === 'function' &&
          (n.props.accessibilityLabel === label ||
            n.findAllByType(Text).some(t => t.props.children === label)),
      )[0]
      .props.onPress();
  });

beforeEach(() => jest.useFakeTimers());
afterEach(() => {
  act(() => screen?.unmount());
  mockAlerting = false;
  Platform.OS = originalOS;
  NativeModules.NativeSettings = originalNative;
  jest.useRealTimers();
});

test('quiet hours switch on and off from the home screen', async () => {
  const setOption = jest.fn();
  await open({ setOption, alarmDetails: async () => ({ quietHours: true }) });
  expect(texts()).not.toContain('2-hour warning');
  const quiet = () =>
    screen.root.findAll(
      n =>
        n.props.accessibilityLabel === 'Quiet hours' &&
        typeof n.props.onPress === 'function',
    )[0];
  expect(quiet().props.accessibilityState.checked).toBe(true);
  await act(async () => quiet().props.onPress());
  expect(setOption).toHaveBeenCalledWith('quietHours', false);
  expect(quiet().props.accessibilityState.checked).toBe(false);
});

test('snooze all asks for a length, then offers to resume', async () => {
  const pauseAlarms = jest.fn();
  const resumeAlarms = jest.fn();
  await open({ pauseAlarms, resumeAlarms });
  await press('Snooze all');
  await press('1 hour');
  expect(pauseAlarms).toHaveBeenCalledWith(60);
  expect(snoozedNote()).toBe(true);
  expect(texts()).toContainEqual(
    expect.stringMatching(/^Back on at \d\d:\d\d, in 1 hr$/),
  );
  await press('Resume now');
  expect(resumeAlarms).toHaveBeenCalled();
  expect(snoozedNote()).toBe(false);
});

test('a running snooze can be extended, up to 24 hours', async () => {
  const pauseAlarms = jest.fn();
  const extendPause = jest.fn();
  await open({ pauseAlarms, extendPause });
  await press('Snooze all');
  await press('1 hour');
  await press('Snooze 15 minutes longer');
  expect(extendPause).toHaveBeenCalledWith(15);
  expect(texts()).toContainEqual(
    expect.stringMatching(/^Back on at \d\d:\d\d, in 1 hr 15 min$/),
  );
  const longer = () =>
    screen.root.findAll(
      n =>
        n.props.accessibilityLabel === 'Snooze 1 hour longer' &&
        typeof n.props.onPress === 'function',
    )[0].props.disabled;
  expect(longer()).toBe(false);
  for (let hour = 0; hour < 22; hour++) await press('Snooze 1 hour longer');
  expect(longer()).toBe(true);
});

test('snooze all takes the first length when nothing is picked', async () => {
  const pauseAlarms = jest.fn();
  await open({ pauseAlarms });
  await press('Snooze all');
  for (let second = 0; second < 5; second++) {
    expect(pauseAlarms).not.toHaveBeenCalled();
    await act(async () => {
      jest.advanceTimersByTime(1000);
    });
  }
  expect(pauseAlarms).toHaveBeenCalledWith(15);
  expect(snoozedNote()).toBe(true);
});

test('a low battery alarm that native turned back on shows as on', async () => {
  let monitoring = false;
  await open({
    getMonitoringEnabled: async () => monitoring,
    alarmDetails: async () => ({ monitoring, autoResume: true }),
  });
  expect(texts()).toContain('Off until 50%');
  monitoring = true;
  await act(async () => {
    jest.advanceTimersByTime(2000);
  });
  expect(texts()).toContain('Rings at 20%');
  expect(await getMonitoringEnabled()).toBe(true);
});

test('a ringing alarm offers other snooze lengths', async () => {
  const respondToAlarm = jest.fn();
  mockAlerting = true;
  await open({
    respondToAlarm,
  });
  expect(texts()).toContain('Snooze 5 min');
  await press('Snooze 30 min');
  expect(respondToAlarm).toHaveBeenCalledWith(false, 30);
  expect(texts()).toContain('Snoozed');
});

test('settings saves each change', async () => {
  const setOption = jest.fn();
  NativeModules.NativeSettings = {
    getOptions: async () => ({ autoResume: false }),
    setOption,
  };
  await act(async () => {
    screen = create(<Settings close={() => {}} />);
  });
  const checked = (accessibilityLabel: string) =>
    screen.root.findAll(
      n =>
        n.props.accessibilityLabel === accessibilityLabel &&
        n.props.accessibilityState,
    )[0].props.accessibilityState.checked;
  expect(checked('Turn low battery alarm back on')).toBe(false);
  const tap = (accessibilityLabel: string) =>
    screen.root
      .findAll(
        n =>
          n.props.accessibilityLabel === accessibilityLabel &&
          typeof n.props.onPress === 'function',
      )[0]
      .props.onPress();
  await act(async () => {
    tap('Turn low battery alarm back on');
    tap('2-hour warning');
  });
  expect(setOption).toHaveBeenCalledWith('autoResume', true);
  expect(setOption).toHaveBeenCalledWith('earlyWarning', true);
});

test('snoozed page shows the level and one battery line', async () => {
  // Quiet hours and an earlier snooze must not add a second alarm message.
  await open({
    alarmDetails: async () => ({
      paused: Date.now() + 3600000,
      quiet: true,
      fullUntil: Date.now() + 60000,
    }),
  });
  expect(texts()).toEqual([
    'Alarms snoozed',
    expect.stringMatching(/^Back on at \d\d:\d\d, in 1 hr$/),
    'Resume now',
    'Snooze longer',
    '+15 min',
    '+1 hr',
    '15%',
    expect.any(String),
  ]);
});
