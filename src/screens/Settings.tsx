import React, { useCallback, useEffect, useState } from 'react';
import {
  AppState,
  BackHandler,
  NativeModules,
  Pressable,
  ScrollView,
  StatusBar,
  StyleSheet,
  Text,
  useColorScheme,
  View,
} from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import DeviceInfo from 'react-native-device-info';
import {
  AlarmSwitch,
  greenDark,
  greenLight,
  redDark,
  redLight,
} from './AlarmSwitch';
import { ink } from './BatteryHandle';

export const SNOOZE_CHOICES = [5, 10, 15, 30, 60];
export const snoozeLabel = (minutes: number) =>
  minutes === 60 ? '1 hour' : minutes + ' min';

type Options = {
  autoResume: boolean;
  earlyWarning: boolean;
  lockScreen: boolean;
};
type Toggle = 'autoResume' | 'earlyWarning' | 'lockScreen';

const defaults: Options = {
  autoResume: true,
  earlyWarning: false,
  lockScreen: true,
};

const toggles: [Toggle, string, string][] = [
  ['autoResume', 'Turn low battery alarm back on', 'Once charge passes 50%.'],
  [
    'earlyWarning',
    '2-hour warning',
    'Ring when about 2 hours of battery are left.',
  ],
  [
    'lockScreen',
    'Show alarm on lock screen',
    'Full screen when the phone is locked.',
  ],
];

export default function Settings({ close }: { close: () => void }) {
  const native = NativeModules.NativeSettings;
  const insets = useSafeAreaInsets();
  const dark = useColorScheme() === 'dark';
  const [options, setOptions] = useState<Options>(defaults);

  useEffect(() => {
    let mounted = true;
    native
      ?.getOptions?.()
      ?.then((saved: Partial<Options> | null) => {
        if (mounted && saved) setOptions({ ...defaults, ...saved });
      })
      .catch(() => {});
    const back = BackHandler.addEventListener('hardwareBackPress', () => {
      close();
      return true;
    });
    return () => {
      mounted = false;
      back.remove();
    };
  }, [close, native]);

  // Whether Android lets the app run freely in the background.
  const [battery, setBattery] = useState({ on: true, blocked: false });
  const [asked, setAsked] = useState(false);
  const checkBattery = useCallback(async () => {
    const power = NativeModules.BatteryOptimization;
    try {
      const [on, blocked] = await Promise.all([
        power?.isIgnoringBatteryOptimizations?.() ?? true,
        power?.isBackgroundRestricted?.() ?? false,
      ]);
      setBattery({ on: !!on && !blocked, blocked: !!blocked });
    } catch {
      // Keep the last known state.
    }
  }, []);
  useEffect(() => {
    checkBattery();
    const sub = AppState.addEventListener('change', state => {
      if (state === 'active') checkBattery();
    });
    return () => sub.remove();
  }, [checkBattery]);
  async function fixBattery() {
    const power = NativeModules.BatteryOptimization;
    // First try Android's one-tap pop-up. After that, or when background use is
    // blocked, only the battery page in Android's settings can change it.
    if (battery.on || battery.blocked || asked) power?.openBatterySettings?.();
    else {
      setAsked(true);
      try {
        await power?.requestIgnoreBatteryOptimizations?.();
      } catch {
        power?.openBatterySettings?.();
      }
      checkBattery();
    }
  }

  const backgroundColor = dark ? '#0D1317' : '#E6EBEC';
  const red = dark ? redDark : redLight;
  const green = dark ? greenDark : greenLight;
  const color = dark ? '#EAF2F6' : ink;
  const border = dark ? '#405360' : '#9CAEB7';
  const controlBorder = dark ? '#657F91' : '#687C88';
  const title = { color, fontFamily: 'ArchivoBold', fontSize: 19 };
  const body = { color, fontFamily: 'Archivo', fontSize: 15, lineHeight: 20 };
  // Supporting text: small and dim, so the setting names stand out.
  const hintStyle = { ...body, fontSize: 13, lineHeight: 17, opacity: 0.6 };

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
          Settings
        </Text>
        <Pressable
          accessibilityRole="button"
          accessibilityLabel="Close settings"
          onPress={close}
          style={[styles.pill, { borderColor: controlBorder }]}
        >
          <Text style={title} maxFontSizeMultiplier={1.15}>
            Done
          </Text>
        </Pressable>
      </View>
      <ScrollView contentContainerStyle={styles.list}>
        {toggles.map(([name, label, hint]) => (
          <View key={name} style={[styles.row, { borderColor: border }]}>
            <View style={styles.across}>
              <Text style={[title, styles.label]} maxFontSizeMultiplier={1.15}>
                {label}
              </Text>
              <AlarmSwitch
                accessibilityLabel={label}
                accessibilityHint={hint}
                value={options[name]}
                onValueChange={v => {
                  setOptions({ ...options, [name]: v });
                  native?.setOption?.(name, v);
                }}
              />
            </View>
            <Text style={hintStyle} maxFontSizeMultiplier={1.2}>
              {hint}
            </Text>
          </View>
        ))}
        <View style={[styles.row, { borderColor: border }]}>
          <View style={styles.across}>
            <Text style={[title, styles.label]} maxFontSizeMultiplier={1.15}>
              Unrestricted battery use
            </Text>
            <Pressable
              accessibilityRole="button"
              accessibilityLabel={
                battery.on
                  ? 'Unrestricted battery use is on. Open battery settings'
                  : 'Turn on unrestricted battery use'
              }
              onPress={fixBattery}
              style={[
                styles.pill,
                battery.on
                  ? styles.plain
                  : { borderColor: red, borderWidth: 2 },
              ]}
            >
              <Text
                style={[title, { color: battery.on ? green : red }]}
                maxFontSizeMultiplier={1.15}
              >
                {battery.on
                  ? 'On'
                  : battery.blocked || asked
                  ? 'Change'
                  : 'Turn on'}
              </Text>
            </Pressable>
          </View>
          <Text style={hintStyle} maxFontSizeMultiplier={1.2}>
            {battery.blocked
              ? 'Blocked. Allow background usage, then choose Unrestricted.'
              : battery.on || !asked
              ? 'Without it, Android may delay or stop alarms.'
              : 'Next, tap Allow background usage, then Unrestricted.'}
          </Text>
        </View>
        <Text style={[hintStyle, styles.version, { borderColor: border }]}>
          Battery Alert {DeviceInfo.getVersion()}
        </Text>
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
    paddingBottom: 10,
  },
  heading: {
    fontFamily: 'ArchivoNarrow',
    includeFontPadding: false,
    fontSize: 52,
  },
  list: { paddingBottom: 24 },
  row: { borderTopWidth: 1, paddingTop: 8, paddingBottom: 12 },
  across: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    minHeight: 46,
  },
  label: { flex: 1, marginRight: 10 },
  pill: {
    borderRadius: 30,
    borderWidth: 1.25,
    paddingHorizontal: 13,
    height: 42,
    justifyContent: 'center',
  },
  plain: { borderWidth: 0, paddingHorizontal: 4 },
  version: { borderTopWidth: 1, paddingTop: 14 },
});
