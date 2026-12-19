import React from 'react';
import {StyleSheet, View} from 'react-native';

export function boltLayout(height: number) {
  const size = Math.min(94, height * 0.17);
  return {size, bottom: (height - size) / 2};
}

export function ChargingBolt({height}: {height: number}) {
  const {size, bottom} = boltLayout(height);
  const triangle = {
    borderBottomWidth: size * 0.59,
    borderLeftWidth: size * 0.42,
  };
  return (
    <View
      pointerEvents="none"
      style={[styles.bolt, {height: size, width: size * 0.6, bottom}]}
    >
      <View style={[styles.triangle, triangle]} />
      <View style={[styles.triangle, triangle, styles.lower]} />
    </View>
  );
}

const styles = StyleSheet.create({
  bolt: {position: 'absolute', alignSelf: 'center'},
  triangle: {
    position: 'absolute',
    width: 0,
    height: 0,
    borderLeftColor: 'transparent',
    borderBottomColor: '#BF8000',
  },
  lower: {right: 0, bottom: 0, transform: [{rotate: '180deg'}]},
});
