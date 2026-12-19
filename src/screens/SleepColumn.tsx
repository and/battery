import React, { useRef } from 'react';
import { View, Text, StyleSheet } from 'react-native';
import type { QuietHours } from '../storage/settings';
import { ink } from './BatteryHandle';

export const formatTime = (m: number) =>
  [Math.floor(m / 60), m % 60].map(n => String(n).padStart(2, '0')).join(':');
export const fromNoon = (m: number) => (m + 720) % 1440;
export function moveTime(minutes: number, other: number, current?: number) {
  const next = fromNoon(Math.round((minutes + 1440) / 15) * 15);
  const distance = Math.abs(next - other);
  if (distance >= 90 && distance <= 1350) return next;
  if (current !== undefined) {
    const curGap = Math.min(Math.abs(current - other), 1440 - Math.abs(current - other));
    const nextGap = Math.min(distance, 1440 - distance);
    if (curGap < 90 && nextGap > curGap) return next;
  }
  return null;
}
export function quietSpans(times: QuietHours): [number, number][] {
  if (times.start === times.end) return [];
  const start = fromNoon(times.start),
    end = fromNoon(times.end);
  return start < end
    ? [[start, end]]
    : [
        [0, end],
        [start, 1440],
      ];
}
const light = '#E6EBEC';
export default function SleepColumn({
  times,
  height,
  change,
  pick,
}: {
  times: QuietHours;
  height: number;
  change: (t: QuietHours) => void;
  pick: (which: keyof QuietHours) => void;
}) {
  const spans = quietSpans(times);
  const largest = spans.length
    ? spans.reduce((best, span) =>
        span[1] - span[0] > best[1] - best[0] ? span : best,
      )
    : null;
  const y = (minutes: number) => (minutes * height) / 1440;
  const origin = useRef({ y: 0, time: 0, moved: false });
  return (
    <View style={[styles.column, { height }]}>
      <View style={styles.cap} />
      {spans.map(([lo, hi], i) => (
        <View
          key={i}
          style={[styles.block, { top: y(lo), height: y(hi - lo) }]}
        />
      ))}
      {Array.from({ length: 13 }, (_, i) => (
        <View key={i} style={[styles.tick, { top: y(i * 120) }]} />
      ))}
      {[0, 720, 1440].map(m => (
        <Text
          key={m}
          style={[styles.hour, { top: y(m) + (m === 1440 ? -22 : 4) }]}
        >
          {m === 720 ? '00:00' : '12:00'}
        </Text>
      ))}
      {largest ? (
        <Text
          allowFontScaling={false}
          style={[styles.moon, { top: y((largest[0] + largest[1]) / 2) - 21 }]}
        >
          ☾
        </Text>
      ) : null}
      {(['start', 'end'] as const).map(which => {
        const value = times[which];
        const other = times[which === 'start' ? 'end' : 'start'];
        const update = (position: number) => {
          const next = moveTime(position, other, value);
          if (next !== null) change({ ...times, [which]: next });
        };
        return (
          <View
            key={which}
            style={[styles.hit, { top: y(fromNoon(value)) - 24 }]}
            accessible
            accessibilityRole="adjustable"
            accessibilityLabel={'Quiet hours ' + which}
            accessibilityValue={{ text: formatTime(value) }}
            accessibilityActions={[
              { name: 'increment' },
              { name: 'decrement' },
              { name: 'activate', label: 'Choose time' },
            ]}
            onAccessibilityAction={({ nativeEvent: { actionName } }) => {
              if (actionName === 'activate') pick(which);
              else
                update(
                  fromNoon(value) + (actionName === 'increment' ? 15 : -15),
                );
            }}
            onStartShouldSetResponder={() => true}
            onResponderTerminationRequest={() => false}
            onResponderGrant={e => {
              origin.current = {
                y: e.nativeEvent.pageY,
                time: fromNoon(value),
                moved: false,
              };
            }}
            onResponderMove={e => {
              if (Math.abs(e.nativeEvent.pageY - origin.current.y) >= 3) {
                origin.current.moved = true;
              }
              update(
                Math.max(
                  0,
                  Math.min(
                    1425,
                    origin.current.time +
                      ((e.nativeEvent.pageY - origin.current.y) * 1440) /
                        height,
                  ),
                ),
              );
            }}
            onResponderRelease={e => {
              if (
                !origin.current.moved &&
                Math.abs(e.nativeEvent.pageY - origin.current.y) < 3
              )
                pick(which);
            }}
          >
            <View style={styles.line} />
            <Text
              allowFontScaling={false}
              numberOfLines={1}
              adjustsFontSizeToFit
              style={styles.pill}
            >
              {formatTime(value)} ↕
            </Text>
          </View>
        );
      })}
    </View>
  );
}
const styles = StyleSheet.create({
  column: {
    flex: 0.35,
    marginTop: 30,
    backgroundColor: '#1C272D',
    alignItems: 'center',
  },
  cap: {
    position: 'absolute',
    top: -14,
    height: 14,
    width: '42%',
    borderTopLeftRadius: 5,
    borderTopRightRadius: 5,
    backgroundColor: light,
  },
  block: { position: 'absolute', backgroundColor: '#204968', width: '100%' },
  tick: {
    position: 'absolute',
    right: 0,
    width: 14,
    height: 1,
    backgroundColor: light,
  },
  hour: {
    position: 'absolute',
    left: 8,
    color: light,
    fontFamily: 'ArchivoBold',
  },
  moon: {
    position: 'absolute',
    color: '#90C2EA',
    fontSize: 36,
    lineHeight: 42,
  },
  hit: {
    position: 'absolute',
    width: '100%',
    height: 48,
    justifyContent: 'center',
    alignItems: 'center',
  },
  line: {
    position: 'absolute',
    backgroundColor: light,
    width: '100%',
    height: 2,
  },
  pill: {
    fontFamily: 'ArchivoBold',
    fontSize: 17,
    color: ink,
    paddingVertical: 8,
    paddingHorizontal: 9,
    borderRadius: 30,
    borderColor: light,
    borderWidth: 2,
    backgroundColor: '#90C2EA',
  },
});
