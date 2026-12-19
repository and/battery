import AsyncStorage from '@react-native-async-storage/async-storage';
import {
  needsSetup,
  finishSetup,
  setThreshold,
  getThreshold,
} from '../src/storage/settings';
import {moveTime, fromNoon, quietSpans} from '../src/screens/SleepColumn';
import {setupSteps} from '../src/screens/Onboarding';

beforeEach(async () => {
  await AsyncStorage.clear();
});

test('partial setup survives a restart and completed setup stays completed', async () => {
  expect(await needsSetup()).toBe(true);
  await setThreshold(24, false);
  expect(await needsSetup()).toBe(true);
  expect(await getThreshold()).toBe(24);
  await finishSetup();
  expect(await needsSetup()).toBe(false);
});
test('an upgrade keeps its existing settings', async () => {
  await setThreshold(33, false);
  expect(await needsSetup()).toBe(false);
  expect(await getThreshold()).toBe(33);
});
test('skips permissions that are already allowed', () => {
  expect(setupSteps(false, false)).toEqual([0, 1, 2, 3, 4]);
  expect(setupSteps(true, false)).toEqual([0, 1, 2, 4]);
  expect(setupSteps(false, true)).toEqual([0, 1, 2, 3]);
  expect(setupSteps(true, true)).toEqual([0, 1, 2]);
});
test('sleep column snaps to quarters and separates handles across noon', () => {
  expect(fromNoon(22 * 60)).toBeLessThan(fromNoon(7 * 60));
  expect(fromNoon(8 * 60)).toBeGreaterThan(fromNoon(16 * 60));
  expect(moveTime(608, 420)).toBe(22 * 60 + 15);
  expect(moveTime(0, 690)).toBeNull();
  expect(moveTime(0, 810)).toBe(720);
});
test('sleep column treats equal times as disabled and lets close handles widen', () => {
  expect(quietSpans({start: 22 * 60, end: 22 * 60})).toEqual([]);
  expect(quietSpans({start: 22 * 60, end: 7 * 60})).toEqual([[600, 1140]]);
  expect(quietSpans({start: 8 * 60, end: 16 * 60})).toEqual([
    [0, 240],
    [1200, 1440],
  ]);
  // Handles picked 30 min apart (22:00 and 22:30): moving away is allowed, closer is rejected.
  const start = 22 * 60;
  const end = 22 * 60 + 30;
  expect(moveTime(fromNoon(end) + 15, start, end)).toBe(22 * 60 + 45);
  expect(moveTime(fromNoon(end) - 15, start, end)).toBeNull();
});
