import React, {useEffect, useRef, useState} from 'react';
import {Text, View, StyleSheet, GestureResponderEvent} from 'react-native';

export const ink = '#14181A';
export const orange = '#FF6943';
export const yellow = '#FFD33E';

export function snapLevel(value: number, charge: boolean) {
  const step = charge ? 5 : 1;
  return Math.min(
    charge ? 100 : 50,
    Math.max(charge ? 60 : 5, Math.round(value / step) * step),
  );
}

export function BatteryHandle({
  charge,
  value,
  height,
  onChange,
  onDrag,
  pick,
  disabled,
  line,
}: {
  charge: boolean;
  value: number;
  height: number;
  onDrag?: (n: number | null) => void;
  onChange: (n: number) => void;
  pick: () => void;
  disabled: boolean;
  line: string;
}) {
  const [drag, setShown] = useState<number | null>(null);
  const onDragRef = useRef(onDrag);
  onDragRef.current = onDrag;
  function setDrag(next: number | null) {
    setShown(next);
    onDragRef.current?.(next);
  }
  useEffect(() => () => onDragRef.current?.(null), []);
  const start = useRef(0);
  const moved = useRef(false);
  const shown = drag ?? value;
  const delta = (e: GestureResponderEvent) =>
    start.current - e.nativeEvent.pageY;
  const position = (e: GestureResponderEvent) =>
    snapLevel(value + (delta(e) * 100) / height, charge);
  return (
    <View
      style={[styles.hit, {top: height * (1 - shown / 100) - 24}]}
      pointerEvents={disabled ? 'none' : 'auto'}
      accessible={!disabled}
      importantForAccessibility={disabled ? 'no-hide-descendants' : 'yes'}
      accessibilityRole="adjustable"
      accessibilityLabel={
        charge ? 'Full charge alarm level' : 'Low battery level'
      }
      accessibilityValue={{
        min: charge ? 60 : 5,
        max: charge ? 100 : 50,
        now: shown,
        text: shown + '%',
      }}
      accessibilityActions={[
        {name: 'increment'},
        {name: 'decrement'},
        {name: 'activate', label: 'Choose percentage'},
      ]}
      onAccessibilityAction={({nativeEvent: {actionName}}) => {
        if (actionName === 'activate') return pick();
        const step = charge ? 5 : 1;
        onChange(
          snapLevel(
            value + (actionName === 'increment' ? step : -step),
            charge,
          ),
        );
      }}
      onStartShouldSetResponder={() => !disabled}
      onResponderTerminationRequest={() => false}
      onResponderGrant={e => {
        start.current = e.nativeEvent.pageY;
        moved.current = false;
        setDrag(value);
      }}
      onResponderMove={e => {
        if (Math.abs(delta(e)) >= 3) moved.current = true;
        setDrag(position(e));
      }}
      onResponderTerminate={() => {
        moved.current = false;
        setDrag(null);
      }}
      onResponderRelease={e => {
        const didMove = moved.current;
        moved.current = false;
        setDrag(null);
        if (disabled) return;
        if (!didMove && Math.abs(delta(e)) < 3) pick();
        else onChange(position(e));
      }}
    >
      <View style={[styles.line, {backgroundColor: line}]} />
      <View
        style={[
          styles.pill,
          {
            backgroundColor: charge ? yellow : orange,
            borderColor: line,
            transform: [{scale: drag === null ? 1 : 1.07}],
          },
        ]}
      >
        <Text maxFontSizeMultiplier={1.15} style={styles.value}>
          {shown}%
        </Text>
        <View>
          <View style={styles.arrow} />
          <View style={[styles.arrow, styles.down]} />
        </View>
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  hit: {
    position: 'absolute',
    width: '100%',
    height: 48,
    alignItems: 'center',
    justifyContent: 'center',
  },
  line: {position: 'absolute', width: '100%', height: 3},
  pill: {
    width: '83%',
    maxWidth: 124,
    height: 46,
    borderRadius: 25,
    borderWidth: 3,
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'center',
    gap: 9,
  },
  value: {fontSize: 19, fontFamily: 'ArchivoBold', color: ink},
  arrow: {
    width: 8,
    height: 8,
    borderLeftWidth: 2,
    borderTopWidth: 2,
    borderColor: ink,
    transform: [{rotate: '45deg'}],
  },
  down: {transform: [{rotate: '225deg'}]},
});
