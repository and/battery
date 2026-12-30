import React from 'react';
import { Pressable, StyleSheet, useColorScheme, View } from 'react-native';
import { ink } from './BatteryHandle';

// Alarm state colours. The pairs also differ in brightness, and the state is
// always written out and shown by the thumb position, so colour is never the
// only cue.
export const redDark = '#FF5A4D';
export const redLight = '#C4281A';
export const greenDark = '#7BE39A';
export const greenLight = '#0B6B34';

export function AlarmSwitch({
  value,
  onValueChange,
  accessibilityLabel,
  accessibilityHint,
  warn,
}: {
  /** Alarm switch: green when on, red when off. */
  warn?: boolean;
  value: boolean;
  onValueChange: (next: boolean) => void;
  accessibilityLabel: string;
  accessibilityHint?: string;
}) {
  const dark = useColorScheme() === 'dark';
  const red = dark ? redDark : redLight;
  const green = dark ? greenDark : greenLight;
  const borderColor = warn
    ? value
      ? green
      : red
    : dark
    ? value
      ? '#659FC7'
      : '#8DA4B3'
    : '#131A20';
  const track = value
    ? warn
      ? green
      : dark
      ? '#83CBFF'
      : '#075EA7'
    : dark
    ? '#34424C'
    : '#C5D0D7';
  const thumb = value
    ? dark
      ? ink
      : '#FFFFFF'
    : warn
    ? red
    : dark
    ? '#EAF2F6'
    : ink;
  return (
    <Pressable
      accessibilityRole="switch"
      accessibilityLabel={accessibilityLabel}
      accessibilityHint={accessibilityHint}
      accessibilityState={{ checked: value }}
      onPress={() => onValueChange(!value)}
      hitSlop={{ top: 5, bottom: 5, left: 4, right: 4 }}
      style={({ pressed }) => [
        styles.switchTarget,
        pressed && { opacity: 0.72 },
      ]}
    >
      <View
        style={[
          styles.track,
          {
            backgroundColor: track,
            borderColor,
            alignItems: value ? 'flex-end' : 'flex-start',
          },
        ]}
      >
        <View style={[styles.thumb, { backgroundColor: thumb }]} />
      </View>
    </Pressable>
  );
}

const styles = StyleSheet.create({
  switchTarget: { height: 40, justifyContent: 'center' },
  track: {
    width: 54,
    height: 31,
    borderRadius: 16,
    borderWidth: 2,
    justifyContent: 'center',
    paddingHorizontal: 3,
  },
  thumb: { height: 21, width: 21, borderRadius: 11 },
});
