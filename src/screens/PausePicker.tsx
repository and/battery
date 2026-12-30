import React, { useEffect, useRef, useState } from 'react';
import {
  BackHandler,
  Pressable,
  ScrollView,
  StatusBar,
  StyleSheet,
  Text,
  useColorScheme,
  View,
} from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { ink } from './BatteryHandle';

/** Lengths for the app-wide snooze, in minutes. */
export const PAUSE_CHOICES: [number, string][] = [
  [15, '15 min'],
  [30, '30 min'],
  [60, '1 hour'],
  [120, '2 hours'],
  [240, '4 hours'],
  [480, '8 hours'],
  [1440, '24 hours'],
];

/** Seconds before the first length is chosen for the user. */
export const AUTO_PICK_SECONDS = 5;

/**
 * Full-screen choice of how long to snooze every alarm. With no choice, the
 * first length is taken after a short countdown, so one tap on Snooze all is enough.
 */
export default function PausePicker({
  pick,
  close,
}: {
  pick: (minutes: number) => void;
  close: () => void;
}) {
  const insets = useSafeAreaInsets();
  const dark = useColorScheme() === 'dark';
  useEffect(() => {
    const back = BackHandler.addEventListener('hardwareBackPress', () => {
      close();
      return true;
    });
    return () => back.remove();
  }, [close]);
  const [left, setLeft] = useState(AUTO_PICK_SECONDS);
  const pickRef = useRef(pick);
  pickRef.current = pick;
  useEffect(() => {
    if (left <= 0) return pickRef.current(PAUSE_CHOICES[0][0]);
    const timer = setTimeout(() => setLeft(left - 1), 1000);
    return () => clearTimeout(timer);
  }, [left]);

  const backgroundColor = dark ? '#0D1317' : '#E6EBEC';
  const color = dark ? '#EAF2F6' : ink;
  const border = dark ? '#657F91' : '#687C88';

  return (
    <View
      style={[
        styles.screen,
        {
          backgroundColor,
          paddingTop: insets.top,
          paddingBottom: insets.bottom,
          paddingLeft: insets.left + 18,
          paddingRight: insets.right + 18,
        },
      ]}
    >
      <StatusBar
        barStyle={dark ? 'light-content' : 'dark-content'}
        backgroundColor={backgroundColor}
      />
      <View style={styles.header}>
        <Text
          accessibilityRole="header"
          allowFontScaling={false}
          style={[styles.heading, { color }]}
        >
          Snooze all
        </Text>
        <Pressable
          accessibilityRole="button"
          accessibilityLabel="Cancel"
          onPress={close}
          style={[styles.cancel, { borderColor: border }]}
        >
          <Text style={[styles.cancelText, { color }]}>Cancel</Text>
        </Pressable>
      </View>
      <Text style={[styles.hint, { color }]} maxFontSizeMultiplier={1.2}>
        No alarm rings for this long. Picks {PAUSE_CHOICES[0][1]} in {left} s.
      </Text>
      <ScrollView contentContainerStyle={styles.list}>
        {PAUSE_CHOICES.map(([minutes, label], i) => (
          <Pressable
            key={minutes}
            accessibilityRole="button"
            accessibilityLabel={label}
            onPress={() => pick(minutes)}
            style={({ pressed }) => [
              styles.choice,
              { borderColor: border },
              // The first length is the one the countdown will take.
              i === 0 && { borderColor: color, borderWidth: 3 },
              pressed && { backgroundColor: dark ? '#1C272D' : '#CCD3D5' },
            ]}
          >
            <Text
              style={[styles.choiceText, { color }]}
              maxFontSizeMultiplier={1.15}
            >
              {label}
            </Text>
            {i === 0 && (
              <Text style={[styles.count, { color }]} allowFontScaling={false}>
                {left} s
              </Text>
            )}
          </Pressable>
        ))}
      </ScrollView>
    </View>
  );
}

const styles = StyleSheet.create({
  screen: { flex: 1 },
  header: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    paddingTop: 14,
  },
  heading: {
    fontFamily: 'ArchivoNarrow',
    includeFontPadding: false,
    fontSize: 52,
  },
  hint: {
    fontFamily: 'Archivo',
    fontSize: 13,
    opacity: 0.6,
    marginBottom: 14,
  },
  cancel: {
    borderRadius: 30,
    borderWidth: 1.25,
    paddingHorizontal: 13,
    height: 42,
    justifyContent: 'center',
  },
  cancelText: { fontFamily: 'ArchivoBold', fontSize: 19 },
  list: { gap: 10, paddingBottom: 24 },
  choice: {
    borderRadius: 36,
    borderWidth: 1.5,
    height: 68,
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    paddingHorizontal: 26,
  },
  count: { fontFamily: 'Archivo', fontSize: 17, opacity: 0.7 },
  choiceText: { fontFamily: 'ArchivoBold', fontSize: 24 },
});
