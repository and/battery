import React, { useEffect, useState, useRef } from 'react';
import {
  BackHandler,
  NativeModules,
  PermissionsAndroid,
  Platform,
  Pressable,
  StatusBar,
  PanResponder,
  StyleSheet,
  Text,
  useWindowDimensions,
  View,
} from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { useBatteryStatus } from '../hooks/useBatteryStatus';
import {
  draftTarget,
  finishSetup,
  getQuietHours,
  getThreshold,
  saveDraftTarget,
  setFullChargeAlertEnabled,
  setQuietHours,
  setThreshold,
  QuietHours,
} from '../storage/settings';
import { requestNotificationPermission } from '../services/NotificationService';
import {
  DEFAULT_THRESHOLD,
  DEFAULT_QUIET_START,
  DEFAULT_QUIET_END,
} from '../utils/constants';
import { BatteryHandle, ink, orange, yellow } from './BatteryHandle';
import BatteryColumn from './BatteryColumn';
import SleepColumn, { formatTime } from './SleepColumn';

const light = '#E6EBEC';
const defaults = { start: DEFAULT_QUIET_START, end: DEFAULT_QUIET_END };
const steps = [
  [
    'When should it ring?',
    'Drag the orange handle. The alarm keeps ringing until you plug in.',
    'Next',
    'Use defaults',
  ],
  [
    'Ring when charged too?',
    'So you know when to unplug. Drag the yellow handle to pick a level.',
    'Turn it on',
    'No charge alarm',
  ],
  [
    'When do you sleep?',
    'Drag the blue handles. A low battery waits until you wake up to ring. The charge alarm stays silent.',
    'Next',
  ],
  [
    'Allow notifications',
    'They tell you why the phone is ringing. Android will ask for your permission next.',
    'Continue',
    'Not now',
  ],
  [
    'Android may stop the alarm',
    'It can shut down battery monitoring during calls or music playback. Turn off battery optimisation for this app and the alarm keeps running.',
    'Keep it running',
    'Later',
  ],
];

export function setupSteps(notifications: boolean, exempt: boolean) {
  return [0, 1, 2, ...(notifications ? [] : [3]), ...(exempt ? [] : [4])];
}

export default function Onboarding({ done }: { done: () => void }) {
  const insets = useSafeAreaInsets();
  const { height, width } = useWindowDimensions();
  const available = height - insets.top - insets.bottom;
  const barHeight = Math.max(1, available - 54);
  const compact = available < 680;
  const { level, isCharging } = useBatteryStatus(false);
  const [pages, setPages] = useState<number[]>([]);
  const [history, setHistory] = useState([0]);
  const historyRef = useRef(history);
  const pagesRef = useRef(pages);
  historyRef.current = history;
  pagesRef.current = pages;
  const page = history[history.length - 1];
  const [low, setLow] = useState(DEFAULT_THRESHOLD);
  const [target, setTarget] = useState(100);
  const [hours, setHours] = useState(defaults);
  const [estimate, setEstimate] = useState<number | null>(null);
  const [drag, setDrag] = useState<number | null>(null);
  const busy = useRef(false);
  const advanceRef = useRef<(secondary?: boolean) => Promise<void>>(
    async () => {},
  );
  const native = NativeModules.NativeSettings;
  const pan = useRef(
    PanResponder.create({
      onMoveShouldSetPanResponder: (_event, gesture) =>
        Math.abs(gesture.dx) > 36 &&
        Math.abs(gesture.dx) > Math.abs(gesture.dy) * 1.25,
      onPanResponderRelease: (_event, gesture) => {
        if (
          busy.current ||
          Math.abs(gesture.dx) < 70 ||
          Math.abs(gesture.dx) < Math.abs(gesture.dy) * 1.3
        )
          return;
        const current = historyRef.current;
        if (gesture.dx < 0) {
          const next =
            pagesRef.current[
              pagesRef.current.indexOf(current[current.length - 1]) + 1
            ];
          if (next !== undefined) advanceRef.current();
        } else if (current.length > 1) {
          setHistory(current.slice(0, -1));
        }
      },
    }),
  ).current;
  useEffect(() => {
    let mounted = true;
    Promise.all([
      getThreshold(),
      draftTarget(),
      getQuietHours(),
      Number(Platform.Version) < 33 ||
        PermissionsAndroid.check(
          PermissionsAndroid.PERMISSIONS.POST_NOTIFICATIONS,
        ),
      NativeModules.BatteryOptimization?.isIgnoringBatteryOptimizations?.() ??
        Promise.resolve(false),
    ])
      .then(([l, t, q, allowed, exempt]) => {
        if (!mounted) return;
        setLow(l);
        setTarget(t);
        setHours(q);
        setPages(setupSteps(allowed, exempt));
      })
      .catch(() => {
        if (mounted) setPages([0, 1, 2]);
      });
    return () => {
      mounted = false;
    };
  }, []);
  useEffect(() => {
    let mounted = true;
    setEstimate(null);
    if (!isCharging && Number(Platform.Version) >= 31)
      native
        ?.dischargeMinutes?.()
        ?.then((m: number | null) => {
          if (mounted) setEstimate(m);
        })
        .catch(() => {});
    return () => {
      mounted = false;
    };
  }, [isCharging, level, native]);
  useEffect(() => {
    const sub = BackHandler.addEventListener('hardwareBackPress', () => {
      if (busy.current) return true;
      if (history.length === 1) return false;
      setHistory(history.slice(0, -1));
      return true;
    });
    return () => sub.remove();
  }, [history]);

  async function advance(secondary = false) {
    if (busy.current) return;
    busy.current = true;
    try {
      let next = pages.indexOf(page) + 1;
      if (page === 0) {
        if (secondary) {
          setLow(DEFAULT_THRESHOLD);
          setTarget(100);
          setHours(defaults);
          await Promise.all([
            setThreshold(DEFAULT_THRESHOLD, false),
            saveDraftTarget(100),
            setQuietHours(defaults, false),
            setFullChargeAlertEnabled(false, false),
          ]);
          next = 3;
        } else await setThreshold(low, false);
      }
      if (page === 1)
        await Promise.all([
          saveDraftTarget(target),
          setFullChargeAlertEnabled(!secondary, false),
        ]);
      if (page === 2) await setQuietHours(hours, false);
      if (page === 3 && !secondary)
        await requestNotificationPermission().catch(() => false);
      if (page === 4 && !secondary) {
        await NativeModules.BatteryOptimization?.requestIgnoreBatteryOptimizations?.().catch(
          () => null,
        );
      }
      if (next >= pages.length) {
        await finishSetup();
        done();
      } else setHistory([...history, pages[next]]);
    } finally {
      busy.current = false;
    }
  }
  advanceRef.current = advance;
  async function pickTime(which: keyof QuietHours) {
    const picked = await native.showTimePicker(hours[which]);
    if (picked != null) setHours({ ...hours, [which]: picked });
  }
  const charge = page === 1;
  const selected = drag ?? (charge ? target : low);
  const setValue = charge ? setTarget : setLow;
  async function pickLevel() {
    const picked = await native.pickLevel(charge, selected);
    if (picked != null) setValue(picked);
  }
  if (!pages.length) return null;
  const [title, body, primary, secondary] = steps[page];
  const color = page === 2 ? light : ink;
  const backgroundColor = [light, yellow, '#0D1317', orange, light][page];
  const big = Math.min(width * 0.134, available * 0.071);
  const hoursLeft =
    page === 0 && !isCharging && estimate && level
      ? (estimate * selected) / level / 60
      : null;
  const text = { color, fontFamily: 'Archivo', fontSize: compact ? 15 : 18 };
  const bold = { ...text, fontFamily: 'ArchivoBold' };
  return (
    <View
      {...pan.panHandlers}
      style={[
        s.screen,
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
        barStyle={page === 2 ? 'light-content' : 'dark-content'}
        backgroundColor={backgroundColor}
      />
      <View
        style={{
          flex: page === 3 ? 1 : 0.65,
          paddingHorizontal: compact ? 14 : 19,
          paddingTop: compact ? 10 : 28,
          paddingBottom: compact ? 6 : 16,
        }}
      >
        <Text style={bold}>
          {pages.indexOf(page) + 1} of {pages.length}
        </Text>
        <Text
          accessibilityRole="header"
          maxFontSizeMultiplier={1.1}
          style={[
            s.number,
            {
              color,
              fontSize: page === 3 ? big * 1.25 : big,
              lineHeight: big * (page === 3 ? 1.27 : 1.02),
              marginVertical: compact ? 10 : 20,
            },
          ]}
        >
          {title}
        </Text>
        <Text maxFontSizeMultiplier={1.14} style={text}>
          {body}
        </Text>
        <View style={s.middle}>
          {page <= 1 && (
            <Pressable
              accessibilityRole="button"
              accessibilityLabel={
                'Choose ' + (charge ? 'full charge' : 'low battery') + ' level'
              }
              onPress={pickLevel}
              style={s.readout}
            >
              <Text
                allowFontScaling={false}
                style={[
                  s.number,
                  {
                    color,
                    fontSize: Math.min(available * 0.132, width * 0.24),
                  },
                ]}
              >
                {selected}
              </Text>
              <Text
                allowFontScaling={false}
                style={[s.number, { color, fontSize: big * 0.72 }]}
              >
                %
              </Text>
            </Pressable>
          )}
          {!!hoursLeft && (
            <>
              <Text style={bold}>
                {hoursLeft < 1
                  ? 'Less than an hour left'
                  : Math.max(1, Math.floor(hoursLeft * 0.8)) +
                    ' to ' +
                    Math.ceil(hoursLeft * 1.2) +
                    ' hours left'}
              </Text>
              <Text style={[text, { fontSize: compact ? 12 : 14 }]}>
                Only an estimate. It may be wrong, and changes with how you use
                your phone.
              </Text>
            </>
          )}
          {page === 2 &&
            (['start', 'end'] as const).map(which => (
              <Pressable
                key={which}
                accessibilityRole="button"
                onPress={() => pickTime(which)}
                style={s.time}
              >
                <Text style={bold}>{which === 'start' ? 'From' : 'To'}</Text>
                <Text
                  allowFontScaling={false}
                  style={[
                    s.number,
                    {
                      color,
                      fontSize: Math.min(width * 0.165, available * 0.09),
                      borderBottomColor: '#8DA4B3',
                      borderBottomWidth: 2,
                    },
                  ]}
                >
                  {formatTime(hours[which])}
                </Text>
              </Pressable>
            ))}
          {page === 3 && (
            <View style={s.bell} accessible={false}>
              <View style={s.stem} />
              <View style={s.dome} />
              <View style={s.rim} />
              <View style={s.clapper} />
            </View>
          )}
        </View>
        <Pressable
          accessibilityRole="button"
          onPress={() => advance()}
          style={[
            s.primary,
            { backgroundColor: color, height: compact ? 54 : 70 },
          ]}
        >
          <Text
            maxFontSizeMultiplier={1.15}
            style={[bold, { color: page === 2 ? ink : light }]}
          >
            {primary}
          </Text>
        </Pressable>
        {secondary && (
          <Pressable
            accessibilityRole="button"
            style={s.secondary}
            onPress={() => advance(true)}
          >
            <Text style={[bold, { textDecorationLine: 'underline' }]}>
              {secondary}
            </Text>
          </Pressable>
        )}
      </View>
      {page === 2 ? (
        <SleepColumn
          height={barHeight}
          times={hours}
          change={setHours}
          pick={pickTime}
        />
      ) : (
        page !== 3 && (
          <BatteryColumn
            height={barHeight}
            level={charge ? selected : level}
            fill={charge ? '#E3AA00' : '#90C2EA'}
            color={ink}
            capColor={page === 2 ? light : ink}
            background={charge ? '#F7C728' : '#CCD3D5'}
          >
            {page === 0 && (
              <View
                style={{
                  position: 'absolute',
                  bottom: 0,
                  width: '100%',
                  height: (barHeight * selected) / 100,
                  backgroundColor: orange,
                }}
              />
            )}
            {page <= 1 && (
              <BatteryHandle
                key={page}
                height={barHeight}
                charge={charge}
                value={charge ? target : low}
                onDrag={setDrag}
                onChange={setValue}
                pick={pickLevel}
                line={ink}
                disabled={false}
              />
            )}
          </BatteryColumn>
        )
      )}
    </View>
  );
}
const s = StyleSheet.create({
  bell: { alignItems: 'center', alignSelf: 'flex-start' },
  stem: { height: 16, width: 16, backgroundColor: ink },
  dome: {
    width: 100,
    height: 96,
    borderTopLeftRadius: 50,
    borderTopRightRadius: 50,
    backgroundColor: ink,
  },
  rim: {
    width: 134,
    borderBottomWidth: 17,
    borderBottomColor: ink,
    borderLeftWidth: 17,
    borderRightWidth: 17,
    borderLeftColor: 'transparent',
    borderRightColor: 'transparent',
  },
  clapper: {
    marginTop: 7,
    width: 42,
    height: 21,
    borderBottomLeftRadius: 21,
    borderBottomRightRadius: 21,
    backgroundColor: ink,
  },
  screen: { flex: 1, flexDirection: 'row' },
  middle: { flex: 1, justifyContent: 'center' },
  number: { fontFamily: 'ArchivoNarrow', includeFontPadding: false },
  readout: { flexDirection: 'row', alignItems: 'flex-start' },
  time: { alignSelf: 'flex-start', marginVertical: 6 },
  primary: { alignItems: 'center', justifyContent: 'center', borderRadius: 50 },
  secondary: { height: 48, alignItems: 'center', justifyContent: 'center' },
});
