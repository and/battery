import React from 'react';
import {act, create, ReactTestRenderer} from 'react-test-renderer';
import {BatteryHandle, snapLevel} from '../src/screens/BatteryHandle';

test('clamps both handles and rounds to alarm-specific steps', () => {
  expect([0, 21.6, 99].map(n => snapLevel(n, false))).toEqual([5, 22, 50]);
  expect([50, 81, 84, 120].map(n => snapLevel(n, true))).toEqual([
    60, 80, 85, 100,
  ]);
});

test('TalkBack can adjust charge level or activate the picker', () => {
  const change = jest.fn();
  const pick = jest.fn();
  let screen!: ReactTestRenderer;
  act(() => {
    screen = create(
      <BatteryHandle
        charge
        height={500}
        value={80}
        onChange={change}
        pick={pick}
        disabled={false}
        line="black"
      />,
    );
  });
  const handle = screen.root.findByProps({accessibilityRole: 'adjustable'});
  for (const actionName of ['increment', 'decrement', 'activate']) {
    handle.props.onAccessibilityAction({nativeEvent: {actionName}});
  }
  expect(change.mock.calls).toEqual([[85], [75]]);
  expect(pick).toHaveBeenCalledTimes(1);
  act(() => screen.unmount());
});

test('drag-and-return does not open picker and unmount clears drag state', () => {
  const change = jest.fn();
  const pick = jest.fn();
  const onDrag = jest.fn();
  let screen!: ReactTestRenderer;
  act(() => {
    screen = create(
      <BatteryHandle
        charge={false}
        height={500}
        value={20}
        onChange={change}
        onDrag={onDrag}
        pick={pick}
        disabled={false}
        line="black"
      />,
    );
  });
  const handle = screen.root.findByProps({accessibilityRole: 'adjustable'});
  expect(handle.props.onResponderTerminationRequest()).toBe(false);

  // Drag away 50px then back to start: should commit change, not open picker.
  act(() => {
    handle.props.onResponderGrant({nativeEvent: {pageY: 200}});
    handle.props.onResponderMove({nativeEvent: {pageY: 150}});
    handle.props.onResponderRelease({nativeEvent: {pageY: 200}});
  });
  expect(pick).not.toHaveBeenCalled();
  expect(change).toHaveBeenCalledWith(20);

  // Unmount mid-drag: parent drag state must be cleared to null.
  onDrag.mockClear();
  act(() => {
    handle.props.onResponderGrant({nativeEvent: {pageY: 200}});
    handle.props.onResponderMove({nativeEvent: {pageY: 180}});
  });
  act(() => screen.unmount());
  expect(onDrag).toHaveBeenLastCalledWith(null);
});
