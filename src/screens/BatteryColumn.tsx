import React from 'react';
import { View, StyleSheet, StyleProp, ViewStyle } from 'react-native';

export default function BatteryColumn({
  height,
  level,
  fill,
  color,
  capColor,
  background,
  lineAt,
  style,
  children,
}: {
  style?: StyleProp<ViewStyle>;
  height: number;
  level: number;
  fill: string;
  color: string;
  capColor?: string;
  background: string;
  lineAt?: (percent: number) => string;
  children?: React.ReactNode;
}) {
  return (
    <View
      style={[styles.battery, { height, backgroundColor: background }, style]}
    >
      <View style={[styles.cap, { backgroundColor: capColor ?? color }]} />
      <View
        style={[
          styles.fill,
          { height: (height * level) / 100, backgroundColor: fill },
        ]}
      />
      {Array.from({ length: 9 }, (_, i) => (
        <View
          key={i}
          style={[
            styles.tick,
            {
              backgroundColor: lineAt?.(90 - i * 10) ?? color,
              top: (height * (i + 1)) / 10,
            },
          ]}
        />
      ))}
      {children}
    </View>
  );
}
const styles = StyleSheet.create({
  battery: { flex: 0.35, marginTop: 30, alignItems: 'center' },
  cap: {
    position: 'absolute',
    top: -14,
    height: 14,
    width: '42%',
    borderTopLeftRadius: 5,
    borderTopRightRadius: 5,
  },
  fill: { position: 'absolute', bottom: 0, width: '100%' },
  tick: { position: 'absolute', right: 0, width: 11, height: 2 },
});
