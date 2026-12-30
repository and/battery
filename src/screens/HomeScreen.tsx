import React, { useState, useEffect, useCallback, useRef } from 'react';
import {
  View,
  Text,
  ScrollView,
  StyleSheet,
  Platform,
  StatusBar,
  useWindowDimensions,
  useColorScheme,
  Pressable,
  Alert,
  AppState,
  NativeModules,
} from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';

import { useBatteryStatus } from '../hooks/useBatteryStatus';
import {
  getThreshold,
  setThreshold as saveThreshold,
  getMonitoringEnabled,
  setMonitoringEnabled as saveMonitoringEnabled,
  getFullChargeAlertEnabled,
  setFullChargeAlertEnabled as saveFullChargeAlertEnabled,
  getQuietHours,
  setQuietHours as saveQuietHours,
  QuietHours,
  getNothingBgAsked,
  setNothingBgAsked,
} from '../storage/settings';
import DeviceInfo from 'react-native-device-info';
import {
  forceCheck,
  fetchAlertingState,
  fetchSnoozedState,
  snoozeAlarm,
  syncNativeSettings,
} from '../services/BatteryMonitor';
import BatteryColumn from './BatteryColumn';
import {
  previewAlarm,
  previewFullChargeAlarm,
  stopPreviewAlarm,
} from '../services/AlarmService';
import {
  DEFAULT_THRESHOLD,
  DEFAULT_QUIET_START,
  DEFAULT_QUIET_END,
} from '../utils/constants';

import { ChargingBolt } from './ChargingBolt';
import {
  AlarmSwitch,
  greenDark,
  greenLight,
  redDark,
  redLight,
} from './AlarmSwitch';
import PausePicker from './PausePicker';
import Settings, { SNOOZE_CHOICES, snoozeLabel } from './Settings';
import { BatteryHandle, ink, orange, yellow } from './BatteryHandle';
import { isInQuietHours } from '../utils/quietHours';
import { levelColor } from '../utils/levelColor';

function clock(minutes: number) {
  return [Math.floor(minutes / 60), minutes % 60]
    .map(v => String(v).padStart(2, '0'))
    .join(':');
}
/** Minutes to add to a running snooze, button text, and text for screen readers. */
const EXTEND_CHOICES: [number, string, string][] = [
  [15, '+15 min', 'Snooze 15 minutes longer'],
  [60, '+1 hr', 'Snooze 1 hour longer'],
];
/** "1 hr 5 min", "2 hr", "14 min": time left, in whole minutes, rounded up. */
export function timeLeft(ms: number) {
  const minutes = Math.max(1, Math.ceil(ms / 60000));
  const h = Math.floor(minutes / 60);
  const m = minutes % 60;
  return [h ? h + ' hr' : '', m ? m + ' min' : ''].filter(Boolean).join(' ');
}
function localTime(ms: number) {
  const d = new Date(ms);
  return clock(d.getHours() * 60 + d.getMinutes());
}

export default function HomeScreen(): React.JSX.Element {
  const [monitoring, setMonitoring] = useState(true);

  const [threshold, setThreshold] = useState(DEFAULT_THRESHOLD);
  const [fullChargeAlert, setFullChargeAlert] = useState(false);
  const { level, isCharging, isFull, forecast } = useBatteryStatus(
    monitoring || fullChargeAlert,
  );
  const [quietHours, setQuietHours] = useState<QuietHours>({
    start: DEFAULT_QUIET_START,
    end: DEFAULT_QUIET_END,
  });
  const [loaded, setLoaded] = useState(false);
  const [alerting, setAlerting] = useState(false);
  const [snoozed, setSnoozed] = useState(false);
  const [alarmActive, setAlarmActive] = useState(false);
  const previewsDisabled = alarmActive || alerting;
  const [preview, setPreview] = useState<'low' | 'full' | null>(null);

  const [settings, setSettings] = useState(false);
  const closeSettings = useCallback(() => setSettings(false), []);
  const [pausing, setPausing] = useState(false);
  const closePausing = useCallback(() => setPausing(false), []);
  const [dragLevel, setDragLevel] = useState<number | null>(null);
  const [target, setTarget] = useState(100);
  const [details, setDetails] = useState<{
    full: boolean;
    until: number;
    reached: number;
    quiet?: boolean;
    quietHours?: boolean;
    offset?: number;
    paused?: number;
    pauseMinutes?: number;
    fullUntil?: number;
    monitoring?: boolean;
    autoResume?: boolean;
  }>({ full: false, until: 0, reached: 0 });
  const [minutes, setMinutes] = useState<number | null>(null);
  const pollEpoch = useRef(0);
  const monitoringRef = useRef(monitoring);
  monitoringRef.current = monitoring;
  const native = NativeModules.NativeSettings;
  const { width, height } = useWindowDimensions();
  const dark = useColorScheme() === 'dark';
  useEffect(() => {
    let active = true;
    setMinutes(null);
    if (isCharging && !isFull)
      native
        ?.chargeMinutes?.()
        ?.then((m: number | null) => {
          if (active) setMinutes(m);
        })
        .catch(() => {});
    return () => {
      active = false;
    };
  }, [isCharging, isFull, level, native]);
  const insets = useSafeAreaInsets();

  useEffect(() => {
    let mounted = true;
    (async () => {
      try {
        const [
          savedThreshold,
          savedMonitoring,
          savedFullChargeAlert,
          savedQuietHours,
        ] = await Promise.all([
          getThreshold(),
          getMonitoringEnabled(),
          getFullChargeAlertEnabled(),
          getQuietHours(),
        ]);
        if (!mounted) return;
        // The alarm can turn itself back on while the app is closed.
        const nativeMonitoring: boolean | null =
          (await NativeModules.NativeSettings?.getMonitoringEnabled?.()) ??
          null;
        if (!mounted) return;
        const monitoringNow = nativeMonitoring ?? savedMonitoring;
        if (monitoringNow !== savedMonitoring)
          await saveMonitoringEnabled(monitoringNow);
        setThreshold(savedThreshold);
        if (Platform.OS === 'android') {
          const savedTarget =
            (await NativeModules.NativeSettings?.getChargeTarget?.()) ?? 100;
          if (!mounted) return;
          setTarget(savedTarget ?? 100);
        }
        setMonitoring(monitoringNow);
        setFullChargeAlert(savedFullChargeAlert);
        setQuietHours(savedQuietHours);
        setLoaded(true);
        await syncNativeSettings();
        if (Platform.OS === 'android' && mounted) {
          const [nothingAsked, manufacturer, backgroundRestricted] =
            await Promise.all([
              getNothingBgAsked(),
              DeviceInfo.getManufacturer(),
              NativeModules.BatteryOptimization?.isBackgroundRestricted?.() ??
                false,
            ]);
          if (
            mounted &&
            manufacturer.toLowerCase() === 'nothing' &&
            backgroundRestricted &&
            !nothingAsked
          ) {
            await setNothingBgAsked();
            if (!mounted) return;
            Alert.alert(
              'Allow background activity',
              'Set Battery use to Unrestricted so alarms can run reliably.',
              [
                { text: 'Later', style: 'cancel' },
                {
                  text: 'Open battery settings',
                  onPress: () =>
                    NativeModules.BatteryOptimization?.openBatterySettings?.(),
                },
              ],
            );
          }
        }
      } catch {
        if (mounted) setLoaded(true);
      }
    })();
    return () => {
      mounted = false;
    };
  }, []);

  useEffect(() => {
    let mounted = true;
    let id: ReturnType<typeof setInterval> | null = null;
    const poll = async () => {
      const epoch = pollEpoch.current;
      try {
        const [alertingNow, snoozedNow, activeNow, state] = await Promise.all([
          fetchAlertingState(),
          fetchSnoozedState(),
          NativeModules.NativeSettings?.isAlarmActive?.() ?? false,
          NativeModules.NativeSettings?.alarmDetails?.(),
        ]);
        if (!mounted || epoch !== pollEpoch.current) return;
        if (state) setDetails(state);
        if (
          typeof state?.monitoring === 'boolean' &&
          state.monitoring !== monitoringRef.current
        ) {
          setMonitoring(state.monitoring);
          saveMonitoringEnabled(state.monitoring);
        }
        setAlerting(alertingNow);
        setSnoozed(snoozedNow);
        setAlarmActive(activeNow);
      } catch {
        // Ignore transient native polling errors
      }
    };
    const startPolling = () => {
      if (id) return;
      poll();
      id = setInterval(poll, 2000);
    };
    const stopPolling = () => {
      if (!id) return;
      clearInterval(id);
      id = null;
    };
    if (AppState.currentState !== 'background') startPolling();
    const sub = AppState.addEventListener('change', state => {
      if (state === 'active') startPolling();
      else if (state === 'background') stopPolling();
    });
    return () => {
      mounted = false;
      stopPolling();
      sub.remove();
    };
  }, []);

  useEffect(() => {
    if (!preview) {
      return;
    }
    if (previewsDisabled) {
      setPreview(null);
      return;
    }
    if (preview === 'full') {
      previewFullChargeAlarm();
    } else {
      previewAlarm();
    }
    const timer = setTimeout(() => setPreview(null), 3000);
    return () => {
      clearTimeout(timer);
      stopPreviewAlarm();
    };
  }, [preview, previewsDisabled]);

  const pausedUntil = details.paused ?? 0;
  if (!loaded) return <View />;
  if (settings && !alarmActive && !alerting)
    return <Settings close={closeSettings} />;
  if (pausing && !alarmActive && !alerting)
    return (
      <PausePicker
        close={closePausing}
        pick={length => {
          setPausing(false);
          pollEpoch.current += 1;
          native?.pauseAlarms?.(length);
          setDetails(d => ({
            ...d,
            paused: Date.now() + length * 60000,
            pauseMinutes: length,
          }));
        }}
      />
    );

  const full = !!details.full && alarmActive;
  const ringing = full || (alerting && !snoozed);
  const paused = (details.paused ?? 0) > Date.now();
  const chargeSnoozed = isCharging && (details.fullUntil ?? 0) > Date.now();
  const quiet = details.quiet ?? isInQuietHours(quietHours);
  const alarmTime = (ms: number) =>
    details.offset == null
      ? localTime(ms)
      : clock(
          (((Math.floor(ms / 60000) + details.offset) % 1440) + 1440) % 1440,
        );
  const low = level <= threshold && !isCharging;
  const backgroundColor = ringing
    ? full
      ? yellow
      : orange
    : dark
    ? '#0D1317'
    : '#E6EBEC';
  const color = dark && !ringing ? '#EAF2F6' : ink;
  // The number turns red as the battery nears the low battery level.
  const numberColor = ringing
    ? ink
    : levelColor(level, threshold, color, dark ? redDark : redLight);
  const fill = ringing
    ? full
      ? '#E2A900'
      : '#D73C13'
    : isCharging
    ? yellow
    : low
    ? orange
    : dark
    ? '#204968'
    : '#90C2EA';
  const nativeAndroid = Platform.OS === 'android';
  const available = height - insets.top - insets.bottom;
  const compact = available < 665;
  const small = available < 565;
  const landscape = width > height;
  const size = Math.min(
    width * (level === 100 ? 0.275 : 0.35),
    available * (small ? 0.14 : 0.175),
    160,
  );
  const lowPosition =
    dragLevel !== null && dragLevel <= 50 ? dragLevel : threshold;
  const chargePosition =
    dragLevel !== null && dragLevel >= 60 ? dragLevel : target;
  const lineAt = (percent: number) =>
    fill === yellow && percent <= level ? ink : color;
  // The settings gear sits above the battery, which gives up that height.
  const gearRow = nativeAndroid ? (compact ? 4 : 14) + (small ? 34 : 40) : 0;
  const barHeight = Math.max(1, available - 54 - (gearRow ? gearRow - 8 : 0));
  const bold = { color, fontFamily: 'ArchivoBold' };
  const regular = { color, fontFamily: 'Archivo', fontSize: compact ? 14 : 16 };
  const controlBorder = dark ? '#657F91' : '#687C88';
  const row = { ...styles.row, borderColor: dark ? '#405360' : '#9CAEB7' };

  async function changeLevel(charge: boolean, n: number) {
    if (charge) {
      setTarget(n);
      native?.setChargeTarget(n);
    } else {
      setThreshold(n);
      await saveThreshold(n);
      forceCheck();
    }
  }
  async function pick(charge: boolean) {
    const next = await native?.pickLevel?.(charge, charge ? target : threshold);
    if (next != null) await changeLevel(charge, next);
  }
  async function toggle(charge: boolean, on: boolean) {
    if (charge) {
      setFullChargeAlert(on);
      await saveFullChargeAlertEnabled(on);
    } else {
      setMonitoring(on);
      // Tell native first, so a poll cannot read the old value back.
      pollEpoch.current += 1;
      native?.setMonitoringEnabled?.(on);
      await saveMonitoringEnabled(on);
      await syncNativeSettings();
    }
    forceCheck();
  }
  async function time(which: 'start' | 'end') {
    const picked = await native?.showTimePicker?.(quietHours[which]);
    if (picked == null) return;
    const next = { ...quietHours, [which]: picked };
    setQuietHours(next);
    await saveQuietHours(next);
    forceCheck();
  }
  const usualSnooze = 5;
  /** Snooze for some minutes. 0 dismisses a charge alarm, or snoozes for the usual time. */
  function respond(length = 0) {
    pollEpoch.current += 1;
    if (nativeAndroid) native?.respondToAlarm?.(full, length);
    else snoozeAlarm();
    const until = Date.now() + (length || usualSnooze) * 60000;
    if (full)
      setDetails({ ...details, full: false, fullUntil: length ? until : 0 });
    else {
      setSnoozed(true);
      setDetails({ ...details, until });
      setAlerting(false);
    }
  }
  function pause() {
    if (!paused) return setPausing(true);
    native?.resumeAlarms?.();
    pollEpoch.current += 1;
    setDetails(d => ({ ...d, paused: 0 }));
  }
  function alarmRow(charge: boolean) {
    const enabled = charge ? fullChargeAlert : monitoring;
    const kind = charge ? 'full' : 'low';
    const label = charge ? 'Full charge alarm' : 'Low battery';
    const percent = charge ? target : threshold;
    return (
      <View style={[row, { paddingVertical: compact ? 2 : 7 }]}>
        <View style={[styles.across, small && { minHeight: 34 }]}>
          <Text
            numberOfLines={1}
            adjustsFontSizeToFit
            style={[
              bold,
              {
                flexShrink: 1,
                marginRight: 6,
                fontSize: width < 350 ? 16 : compact ? 17 : 19,
              },
            ]}
            maxFontSizeMultiplier={1.15}
          >
            {label}
          </Text>
          <AlarmSwitch
            accessibilityLabel={
              charge ? 'Full charge alarm' : 'Low battery alarm'
            }
            warn
            value={enabled}
            onValueChange={v => toggle(charge, v)}
          />
        </View>
        <View style={[styles.across, small && { minHeight: 34 }]}>
          <Pressable
            accessibilityRole="button"
            disabled={!enabled}
            onPress={() => pick(charge)}
            accessibilityLabel={'Choose ' + label.toLowerCase() + ' level'}
            style={[styles.tap, small && { minHeight: 34 }]}
          >
            <Text
              maxFontSizeMultiplier={1.15}
              adjustsFontSizeToFit
              numberOfLines={1}
              style={[
                regular,
                enabled
                  ? { color: dark ? greenDark : greenLight }
                  : {
                      color: dark ? redDark : redLight,
                      fontFamily: 'ArchivoBold',
                    },
              ]}
            >
              {enabled
                ? 'Rings at ' + percent + '%'
                : !charge && details.autoResume
                ? 'Off until 50%'
                : 'Off'}
            </Text>
          </Pressable>
          <Pressable
            accessibilityLabel={
              charge ? 'Preview full charge alarm' : 'Preview low battery alarm'
            }
            accessibilityRole="button"
            disabled={previewsDisabled}
            accessibilityState={{
              disabled: previewsDisabled,
              busy: preview === kind,
            }}
            onPress={() => setPreview(preview === kind ? null : kind)}
            style={[
              styles.play,
              { borderColor: controlBorder },
              small && { height: 34 },
              previewsDisabled && { opacity: 0.4 },
            ]}
          >
            <Text style={bold} maxFontSizeMultiplier={1.15}>
              {preview === kind ? '■  Stop' : '▶  Play'}
            </Text>
          </Pressable>
        </View>
      </View>
    );
  }
  const goal = fullChargeAlert ? target : 100;
  const eta =
    minutes && level < goal
      ? Math.max(1, Math.round((minutes * (goal - level)) / (100 - level)))
      : null;
  const fallback =
    !monitoring && !fullChargeAlert
      ? 'Turn on monitoring to estimate battery life'
      : isCharging
      ? 'Battery life will be estimated after you unplug'
      : 'Estimating battery life from recent use…';
  // While plugged in, the estimate reads "About 18 hr to 27 hr on battery".
  const remaining = forecast?.range
    ? isCharging
      ? forecast.range.replace(/ left$/, ' on battery')
      : forecast.range
    : nativeAndroid
    ? fallback
    : 'On battery';
  const headline = ringing
    ? full
      ? 'Unplug it'
      : 'Plug in\nnow'
    : snoozed || chargeSnoozed
    ? 'Snoozed'
    : quiet
    ? 'Quiet until ' + clock(quietHours.end)
    : isCharging && level >= goal
    ? isFull
      ? 'Fully charged'
      : 'Ready to unplug'
    : isCharging && eta
    ? goal + '% in about ' + eta + ' min'
    : remaining;
  const detail = full
    ? 'Reached ' + target + '% at ' + alarmTime(details.reached) + '.'
    : ringing
    ? 'The alarm stops as soon as you connect the charger.'
    : snoozed
    ? 'Rings again at ' + alarmTime(details.until) + ' unless you plug in.'
    : chargeSnoozed
    ? 'Rings again at ' +
      alarmTime(details.fullUntil ?? 0) +
      ' unless you unplug.'
    : quiet
    ? 'Alarms are silent until then.'
    : isCharging
    ? headline === remaining
      ? 'Charging'
      : ''
    : forecast?.previous
    ? 'Based on previous use'
    : headline === 'On battery'
    ? ''
    : 'On battery';

  // One battery line on the snoozed page: time to the target while charging,
  // else the estimate.
  const batteryLine =
    isCharging && eta ? goal + '% in about ' + eta + ' min' : remaining;

  // Near the low battery level the battery lines stop being faint: they take the
  // same red shade as the big number, in bold and larger, so a snooze cannot hide
  // a battery that is running out.
  const nearLow = level < threshold + 15;
  const levelTint = nearLow ? numberColor : color;
  // Share of the snooze still left, 1 to 0. Full when the length is unknown.
  const snoozeLeft = details.pauseMinutes
    ? Math.min(
        1,
        Math.max(
          0,
          (pausedUntil - Date.now()) / (details.pauseMinutes * 60000),
        ),
      )
    : 1;
  const extend = (minutes: number) => {
    pollEpoch.current += 1;
    native?.extendPause?.(minutes);
    setDetails(d => ({
      ...d,
      paused: (d.paused ?? 0) + minutes * 60000,
      pauseMinutes: d.pauseMinutes ? d.pauseMinutes + minutes : 0,
    }));
  };
  if (paused && !ringing)
    // Snoozed: nothing to set, so the page offers only more time or the way back.
    return (
      <View
        style={[
          styles.snoozedPage,
          {
            backgroundColor,
            paddingTop: insets.top,
            paddingBottom: insets.bottom,
          },
        ]}
      >
        <StatusBar
          barStyle={dark ? 'light-content' : 'dark-content'}
          backgroundColor={backgroundColor}
        />
        <ScrollView
          style={styles.snoozedScroll}
          contentContainerStyle={styles.snoozedContent}
        >
          <Text
            allowFontScaling={false}
            numberOfLines={1}
            adjustsFontSizeToFit
            style={[styles.number, styles.snoozedTitle, { color }]}
          >
            Alarms snoozed
          </Text>
          <Text
            maxFontSizeMultiplier={1.2}
            style={[regular, styles.faint, styles.back]}
          >
            {'Back on at ' +
              alarmTime(pausedUntil) +
              ', in ' +
              timeLeft(pausedUntil - Date.now())}
          </Text>
          {/* Shrinks like a countdown. Empty means alarms are back. */}
          <View style={[styles.track, { backgroundColor: controlBorder }]}>
            <View
              style={[
                styles.progress,
                { backgroundColor: color, width: `${snoozeLeft * 100}%` },
              ]}
            />
          </View>
          <Pressable
            accessibilityRole="button"
            accessibilityHint="Lets alarms ring again"
            onPress={pause}
            style={[styles.action, styles.resume, { backgroundColor: color }]}
          >
            <Text style={[styles.actionText, { color: backgroundColor }]}>
              Resume now
            </Text>
          </Pressable>
          <Text
            maxFontSizeMultiplier={1.2}
            style={[regular, styles.faint, styles.extendLabel]}
          >
            Snooze longer
          </Text>
          <View style={styles.extendRow}>
            {EXTEND_CHOICES.map(([minutes, label, spoken]) => {
              // A snooze can run for 24 hours at most.
              const tooLong =
                pausedUntil + minutes * 60000 > Date.now() + 1440 * 60000;
              return (
                <Pressable
                  key={minutes}
                  accessibilityRole="button"
                  accessibilityLabel={spoken}
                  accessibilityState={{ disabled: tooLong }}
                  disabled={tooLong}
                  onPress={() => extend(minutes)}
                  style={[
                    styles.extend,
                    { borderColor: controlBorder },
                    tooLong && { opacity: 0.35 },
                  ]}
                >
                  <Text style={bold} maxFontSizeMultiplier={1.15}>
                    {label}
                  </Text>
                </Pressable>
              );
            })}
          </View>
          <View
            accessible
            accessibilityLabel={`Battery ${level}%`}
            style={[styles.levelRow, nearLow && { opacity: 1 }]}
          >
            <View style={[styles.cell, { borderColor: levelTint }]}>
              <View
                style={[
                  styles.cellFill,
                  { backgroundColor: levelTint, width: `${level}%` },
                ]}
              />
            </View>
            <View style={[styles.cellTip, { backgroundColor: levelTint }]} />
            <Text
              allowFontScaling={false}
              style={[styles.number, styles.snoozedLevel, { color: levelTint }]}
            >
              {level}%
            </Text>
          </View>
          <Text
            maxFontSizeMultiplier={1.2}
            style={[
              regular,
              styles.faint,
              styles.estimate,
              nearLow && { color: numberColor, opacity: 1 },
            ]}
          >
            {batteryLine}
          </Text>
        </ScrollView>
      </View>
    );

  const info = (
    <View style={styles.info}>
      {nativeAndroid && !ringing && (
        <View style={styles.top}>
          <Pressable
            accessibilityRole="button"
            accessibilityHint="Stops every alarm for a while"
            onPress={pause}
            style={[
              styles.play,
              { borderColor: controlBorder },
              small && { height: 34 },
            ]}
          >
            <Text style={bold} maxFontSizeMultiplier={1.15}>
              Snooze all
            </Text>
          </Pressable>
        </View>
      )}
      <View style={styles.percent}>
        <Text
          allowFontScaling={false}
          style={[styles.number, { fontSize: size, color: numberColor }]}
        >
          {level}
        </Text>
        <Text
          allowFontScaling={false}
          style={[
            styles.number,
            {
              fontSize: size * 0.39,
              color: numberColor,
              marginTop: size * 0.06,
            },
          ]}
        >
          %
        </Text>
      </View>
      <Text
        maxFontSizeMultiplier={1.2}
        adjustsFontSizeToFit
        minimumFontScale={0.6}
        numberOfLines={headline === remaining ? 1 : 3}
        style={[
          bold,
          {
            fontSize: ringing
              ? Math.min(width * 0.146, available * 0.1)
              : small
              ? 17
              : compact
              ? 20
              : 23,
          },
          ringing && styles.number,
        ]}
      >
        {headline}
      </Text>
      {detail !== '' && (
        <Text maxFontSizeMultiplier={1.2} style={[regular, styles.detail]}>
          {detail}
        </Text>
      )}
      {headline !== remaining && (forecast || !ringing) && (
        <Text
          maxFontSizeMultiplier={1.15}
          adjustsFontSizeToFit
          minimumFontScale={0.6}
          numberOfLines={1}
          style={[regular, styles.detail]}
        >
          {remaining}
        </Text>
      )}
      {!small && forecast?.until && (
        <Text style={regular}>{forecast.until}</Text>
      )}
      {forecast?.notice && <Text style={bold}>{forecast.notice}</Text>}
    </View>
  );

  return (
    <View
      style={[
        styles.screen,
        {
          backgroundColor,
          paddingTop: insets.top,
          paddingBottom: insets.bottom,
          paddingLeft: insets.left,
          paddingRight: insets.right,
        },
      ]}
    >
      <StatusBar
        barStyle={dark && !ringing ? 'light-content' : 'dark-content'}
        backgroundColor={backgroundColor}
      />
      <View
        style={[
          styles.left,
          {
            paddingHorizontal: compact ? 12 : 18,
            paddingTop: compact ? 4 : 14,
            paddingBottom: compact ? 8 : 18,
            flexDirection: landscape ? 'row' : 'column',
          },
        ]}
      >
        {info}
        {ringing ? (
          <View style={landscape && styles.landscape}>
            {nativeAndroid && (
              <>
                <Text style={[regular, { color: ink }]}>
                  {full ? 'Or snooze for' : 'Or snooze longer'}
                </Text>
                <View style={styles.choices}>
                  {SNOOZE_CHOICES.filter(n => full || n !== usualSnooze).map(
                    n => (
                      <Pressable
                        key={n}
                        accessibilityRole="button"
                        accessibilityLabel={'Snooze ' + snoozeLabel(n)}
                        onPress={() => respond(n)}
                        style={styles.choice}
                      >
                        <Text
                          style={styles.choiceText}
                          maxFontSizeMultiplier={1.15}
                        >
                          {snoozeLabel(n)}
                        </Text>
                      </Pressable>
                    ),
                  )}
                </View>
              </>
            )}
            <Pressable
              accessibilityRole="button"
              onPress={() => respond()}
              style={styles.action}
            >
              <Text style={styles.actionText}>
                {full ? 'Dismiss' : 'Snooze ' + snoozeLabel(usualSnooze)}
              </Text>
            </Pressable>
          </View>
        ) : (
          <View style={landscape && styles.landscape}>
            {alarmRow(true)}
            {alarmRow(false)}
            <View style={[row, { paddingTop: compact ? 2 : 6 }]}>
              <View style={[styles.across, small && { minHeight: 34 }]}>
                <Text
                  style={[
                    bold,
                    { fontSize: width < 350 ? 16 : compact ? 17 : 19 },
                  ]}
                >
                  Quiet hours
                </Text>
                {nativeAndroid && (
                  <AlarmSwitch
                    accessibilityLabel="Quiet hours"
                    accessibilityHint="Keeps alarms silent between these times"
                    value={details.quietHours !== false}
                    onValueChange={v => {
                      pollEpoch.current += 1;
                      native?.setOption?.('quietHours', v);
                      setDetails(d => ({
                        ...d,
                        quietHours: v,
                        quiet: undefined,
                      }));
                    }}
                  />
                )}
              </View>
              <View
                style={[
                  styles.across,
                  small && { minHeight: 34 },
                  details.quietHours === false && { opacity: 0.45 },
                ]}
              >
                {(['start', 'end'] as const).map(which => (
                  <React.Fragment key={which}>
                    {which === 'end' && <Text style={regular}>to</Text>}
                    <Pressable
                      accessibilityRole="button"
                      accessibilityLabel={
                        'Quiet hours ' + which + ' ' + clock(quietHours[which])
                      }
                      onPress={() => time(which)}
                    >
                      <Text
                        allowFontScaling={false}
                        style={[
                          styles.number,
                          {
                            color,
                            fontSize: Math.min(
                              landscape ? 24 : 40,
                              width * 0.093,
                            ),
                            borderBottomWidth: 1.25,
                            borderColor: controlBorder,
                          },
                        ]}
                      >
                        {clock(quietHours[which])}
                      </Text>
                    </Pressable>
                  </React.Fragment>
                ))}
              </View>
            </View>
          </View>
        )}
      </View>
      <View style={styles.right}>
        {nativeAndroid && (
          <View style={[styles.gearRow, { height: gearRow }]}>
            {!ringing && (
              <Text
                allowFontScaling={false}
                numberOfLines={1}
                accessibilityLabel={'Version ' + DeviceInfo.getVersion()}
                style={[styles.version, { color, lineHeight: small ? 34 : 40 }]}
              >
                v{DeviceInfo.getVersion()}
              </Text>
            )}
            {!ringing && (
              <Pressable
                accessibilityRole="button"
                accessibilityLabel="Settings"
                onPress={() => setSettings(true)}
                hitSlop={4}
                style={[
                  styles.play,
                  styles.gear,
                  { borderColor: controlBorder },
                  small && { height: 34, width: 34 },
                ]}
              >
                <Text allowFontScaling={false} style={{ color, fontSize: 22 }}>
                  {'\u2699\uFE0E'}
                </Text>
              </Pressable>
            )}
          </View>
        )}
        <BatteryColumn
          style={nativeAndroid && styles.shortBattery}
          height={barHeight}
          level={level}
          fill={fill}
          color={color}
          lineAt={lineAt}
          background={
            ringing
              ? full
                ? '#F7C728'
                : '#F4562E'
              : dark
              ? '#1C272D'
              : '#CCD3D5'
          }
        >
          {isCharging && !ringing && <ChargingBolt height={barHeight} />}
          {[true, false].map(
            charge =>
              !ringing &&
              (charge ? fullChargeAlert : monitoring) && (
                <BatteryHandle
                  key={String(charge)}
                  charge={charge}
                  height={barHeight}
                  value={charge ? target : threshold}
                  onDrag={setDragLevel}
                  onChange={v => changeLevel(charge, v)}
                  pick={() => pick(charge)}
                  line={lineAt(charge ? chargePosition : lowPosition)}
                />
              ),
          )}
        </BatteryColumn>
      </View>
    </View>
  );
}

const styles = StyleSheet.create({
  screen: { flex: 1, flexDirection: 'row' },
  left: { flex: 0.65, justifyContent: 'space-between' },
  info: { flex: 1 },
  percent: { flexDirection: 'row', alignItems: 'flex-start' },
  number: { fontFamily: 'ArchivoNarrow', includeFontPadding: false },
  detail: { marginTop: 5 },
  row: { borderTopWidth: 1 },
  across: {
    flexDirection: 'row',
    alignItems: 'center',
    justifyContent: 'space-between',
    minHeight: 42,
  },
  tap: { justifyContent: 'center', minHeight: 42, flex: 1 },
  play: {
    borderRadius: 30,
    borderWidth: 1.25,
    paddingHorizontal: 13,
    height: 40,
    justifyContent: 'center',
  },
  top: {
    flexDirection: 'row',
    alignItems: 'center',
    gap: 8,
    marginBottom: 4,
  },
  snoozedPage: { flex: 1 },
  snoozedScroll: { flex: 1 },
  snoozedContent: {
    flexGrow: 1,
    alignItems: 'center',
    justifyContent: 'center',
    paddingHorizontal: 28,
    paddingVertical: 16,
  },
  snoozedTitle: { fontSize: 48, textAlign: 'center', alignSelf: 'stretch' },
  resume: { alignSelf: 'stretch', marginTop: 32 },
  extendLabel: { fontSize: 14, marginTop: 20 },
  extendRow: {
    alignSelf: 'stretch',
    flexDirection: 'row',
    gap: 8,
    marginTop: 8,
    marginBottom: 32,
  },
  extend: {
    flex: 1,
    minHeight: 48,
    borderWidth: 1,
    borderRadius: 24,
    alignItems: 'center',
    justifyContent: 'center',
  },
  track: {
    alignSelf: 'stretch',
    height: 6,
    borderRadius: 3,
    marginTop: 20,
    overflow: 'hidden',
  },
  progress: { height: '100%', borderRadius: 3 },
  back: { fontSize: 16, marginTop: 10, opacity: 0.7 },
  faint: { fontSize: 15, textAlign: 'center', opacity: 0.6, marginTop: 4 },
  // Battery lines sit below the button in weaker tints. The estimate is the brightest.
  levelRow: { flexDirection: 'row', alignItems: 'center', opacity: 0.6 },
  cell: {
    width: 44,
    height: 24,
    borderWidth: 2,
    borderRadius: 6,
    padding: 2,
  },
  cellFill: { height: '100%', borderRadius: 2 },
  cellTip: {
    width: 3,
    height: 10,
    marginLeft: 1,
    marginRight: 10,
    borderTopRightRadius: 2,
    borderBottomRightRadius: 2,
  },
  snoozedLevel: { fontSize: 34 },
  estimate: { fontSize: 18, marginTop: 6, opacity: 0.9 },
  gear: { width: 40, paddingHorizontal: 0, alignItems: 'center' },
  right: { flex: 0.35 },
  version: { fontFamily: 'Archivo', fontSize: 13, opacity: 0.5 },
  gearRow: {
    flexDirection: 'row',
    gap: 8,
    justifyContent: 'flex-end',
    alignItems: 'flex-end',
    paddingRight: 12,
  },
  shortBattery: { flex: 0, marginTop: 22 },
  action: {
    backgroundColor: ink,
    borderRadius: 50,
    alignItems: 'center',
    justifyContent: 'center',
    height: 72,
  },
  choices: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    gap: 6,
    marginTop: 6,
    marginBottom: 12,
  },
  choice: {
    borderWidth: 2,
    borderColor: ink,
    borderRadius: 24,
    height: 44,
    paddingHorizontal: 12,
    justifyContent: 'center',
  },
  choiceText: { fontFamily: 'ArchivoBold', fontSize: 15, color: ink },
  actionText: { fontFamily: 'ArchivoBold', fontSize: 20, color: 'white' },
  landscape: { flex: 1, alignSelf: 'flex-end' },
});
