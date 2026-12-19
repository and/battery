import React, { useState, useEffect, useCallback, useRef } from 'react';
import {
  View,
  Text,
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
import { BatteryHandle, ink, orange, yellow } from './BatteryHandle';
import { isInQuietHours } from '../utils/quietHours';

function clock(minutes: number) {
  return [Math.floor(minutes / 60), minutes % 60]
    .map(v => String(v).padStart(2, '0'))
    .join(':');
}
function localTime(ms: number) {
  const d = new Date(ms);
  return clock(d.getHours() * 60 + d.getMinutes());
}

function AlarmSwitch({
  value,
  onValueChange,
  accessibilityLabel,
  accessibilityHint,
}: {
  value: boolean;
  onValueChange: (next: boolean) => void;
  accessibilityLabel: string;
  accessibilityHint?: string;
}) {
  const dark = useColorScheme() === 'dark';
  const borderColor = dark ? (value ? '#659FC7' : '#8DA4B3') : '#131A20';
  const track = value
    ? dark
      ? '#83CBFF'
      : '#075EA7'
    : dark
    ? '#34424C'
    : '#C5D0D7';
  const thumb = value ? (dark ? ink : '#FFFFFF') : dark ? '#EAF2F6' : ink;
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

export default function HomeScreen(): React.JSX.Element {
  const [monitoring, setMonitoring] = useState(true);

  const [earlyWarning, setEarlyWarning] = useState(false);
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

  const [dragLevel, setDragLevel] = useState<number | null>(null);
  const [target, setTarget] = useState(100);
  const [details, setDetails] = useState<{
    full: boolean;
    until: number;
    reached: number;
    quiet?: boolean;
    offset?: number;
  }>({ full: false, until: 0, reached: 0 });
  const [minutes, setMinutes] = useState<number | null>(null);
  const pollEpoch = useRef(0);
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
        setThreshold(savedThreshold);
        if (Platform.OS === 'android') {
          const [savedTarget, savedEarly] = await Promise.all([
            NativeModules.NativeSettings?.getChargeTarget?.() ?? 100,
            NativeModules.NativeSettings?.getEarlyWarning?.() ?? false,
          ]);
          if (!mounted) return;
          setTarget(savedTarget ?? 100);
          setEarlyWarning(savedEarly ?? false);
        }
        setMonitoring(savedMonitoring);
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

  if (!loaded) return <View />;

  const full = details.full && alarmActive;
  const ringing = full || (alerting && !snoozed);
  const quiet = details.quiet ?? isInQuietHours(quietHours);
  const alarmTime = (ms: number) =>
    details.offset == null
      ? localTime(ms)
      : clock((((Math.floor(ms / 60000) + details.offset) % 1440) + 1440) % 1440);
  const low = level <= threshold && !isCharging;
  const backgroundColor = ringing
    ? full
      ? yellow
      : orange
    : dark
    ? '#0D1317'
    : '#E6EBEC';
  const color = dark && !ringing ? '#EAF2F6' : ink;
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
  const barHeight = Math.max(1, available - 54);
  const bold = { color, fontFamily: 'ArchivoBold' };
  const regular = { color, fontFamily: 'Archivo', fontSize: compact ? 14 : 16 };
  const controlBorder = dark ? '#657F91' : '#687C88';
  const row = { ...styles.row, borderColor: dark ? '#405360' : '#9CAEB7' };
  const nativeAndroid = Platform.OS === 'android';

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
  function respond() {
    pollEpoch.current += 1;
    if (nativeAndroid) native?.respondToAlarm?.(full);
    else snoozeAlarm();
    if (full) setDetails({ ...details, full: false });
    else {
      setSnoozed(true);
      setDetails({ ...details, until: Date.now() + 300000 });
      setAlerting(false);
    }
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
            <Text maxFontSizeMultiplier={1.15} style={regular}>
              {enabled ? 'Rings at ' + percent + '%' : 'Off'}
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
  const remaining =
    forecast?.range ?? (nativeAndroid ? fallback : 'On battery');
  const headline = ringing
    ? full
      ? 'Unplug it'
      : 'Plug in\nnow'
    : snoozed
    ? 'Snoozed'
    : quiet
    ? 'Quiet until ' + clock(quietHours.end)
    : isCharging && level >= goal
    ? isFull
      ? 'Fully charged'
      : 'Ready to unplug'
    : isCharging && eta
    ? goal + '% in about ' + eta + (eta === 1 ? ' minute' : ' minutes')
    : remaining;
  const detail = full
    ? 'Reached ' + target + '% at ' + alarmTime(details.reached) + '.'
    : ringing
    ? 'The alarm stops as soon as you connect the charger.'
    : snoozed
    ? 'Rings again at ' + alarmTime(details.until) + ' unless you plug in.'
    : quiet
    ? 'Alarms are silent until then.'
    : forecast?.previous
    ? isCharging
      ? 'If unplugged now, based on previous use'
      : 'Based on previous use'
    : isCharging
    ? 'Charging'
    : headline === 'On battery'
    ? ''
    : 'On battery';

  const info = (
    <View style={styles.info}>
      <View style={styles.percent}>
        <Text
          allowFontScaling={false}
          style={[styles.number, { fontSize: size, color }]}
        >
          {level}
        </Text>
        <Text
          allowFontScaling={false}
          style={[
            styles.number,
            { fontSize: size * 0.39, color, marginTop: size * 0.06 },
          ]}
        >
          %
        </Text>
      </View>
      <Text
        maxFontSizeMultiplier={1.2}
        adjustsFontSizeToFit
        numberOfLines={3}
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
      <Text maxFontSizeMultiplier={1.2} style={[regular, styles.detail]}>
        {detail}
      </Text>
      {headline !== remaining && (forecast || !ringing) && (
        <Text maxFontSizeMultiplier={1.15} style={[regular, styles.detail]}>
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
          <Pressable
            accessibilityRole="button"
            onPress={respond}
            style={[styles.action, landscape && styles.landscape]}
          >
            <Text style={styles.actionText}>
              {full ? 'Dismiss' : 'Snooze 5 min'}
            </Text>
          </Pressable>
        ) : (
          <View style={landscape && styles.landscape}>
            {alarmRow(true)}
            {alarmRow(false)}
            {nativeAndroid && monitoring && (
              <View style={row}>
                <View style={[styles.across, small && { minHeight: 34 }]}>
                  <Text maxFontSizeMultiplier={1.1} style={regular}>
                    2-hour warning
                  </Text>
                  <AlarmSwitch
                    accessibilityLabel="Early warning"
                    accessibilityHint="Also sound the alarm with two hours left"
                    value={earlyWarning}
                    onValueChange={v => {
                      setEarlyWarning(v);
                      native?.setEarlyWarning(v);
                    }}
                  />
                </View>
              </View>
            )}
            <View style={[row, { paddingTop: compact ? 4 : 12 }]}>
              <Text
                style={[
                  bold,
                  { fontSize: width < 350 ? 16 : compact ? 17 : 19 },
                ]}
              >
                Quiet hours
              </Text>
              <View style={[styles.across, small && { minHeight: 34 }]}>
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
      <BatteryColumn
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
            (charge ? fullChargeAlert : monitoring) && (
              <BatteryHandle
                key={String(charge)}
                charge={charge}
                height={barHeight}
                value={charge ? target : threshold}
                onDrag={setDragLevel}
                onChange={v => changeLevel(charge, v)}
                pick={() => pick(charge)}
                disabled={ringing}
                line={lineAt(charge ? chargePosition : lowPosition)}
              />
            ),
        )}
      </BatteryColumn>
    </View>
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
  action: {
    backgroundColor: ink,
    borderRadius: 50,
    alignItems: 'center',
    justifyContent: 'center',
    height: 72,
  },
  actionText: { fontFamily: 'ArchivoBold', fontSize: 20, color: 'white' },
  landscape: { flex: 1, alignSelf: 'flex-end' },
});
