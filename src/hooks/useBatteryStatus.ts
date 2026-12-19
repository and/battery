import {useState, useEffect, useCallback, useRef} from 'react';
import DeviceInfo from 'react-native-device-info';
import {
  AppState,
  NativeEventEmitter,
  NativeModules,
  Platform,
} from 'react-native';

interface Forecast {
  level: number;
  range: string;
  previous: boolean;
  until: string | null;
  notice: string | null;
}

interface BatteryStatus {
  forecast: Forecast | null;
  level: number; // 0-100
  isCharging: boolean; // plugged in, including when full
  isFull: boolean;
  refreshing: boolean;
  refresh: () => void;
}

export function useBatteryStatus(monitoring = true): BatteryStatus {
  const [forecast, setForecast] = useState<Forecast | null>(null);
  const [level, setLevel] = useState(100);
  const [isCharging, setIsCharging] = useState(false);
  const [isFull, setIsFull] = useState(false);
  const [refreshing, setRefreshing] = useState(false);
  const mounted = useRef(true);
  const requestId = useRef(0);
  const retryTimer = useRef<ReturnType<typeof setTimeout> | null>(null);

  const fetchStatus = useCallback(
    async (allowRetry = false) => {
      const id = ++requestId.current;
      if (retryTimer.current) {
        clearTimeout(retryTimer.current);
        retryTimer.current = null;
      }
      try {
        // isBatteryCharging() is false once the battery is full, even while
        // plugged in, so read the battery state instead.
        const {batteryLevel = -1, batteryState} =
          await DeviceInfo.getPowerState();
        if (!mounted.current || id !== requestId.current) {
          return;
        }
        // batteryLevel returns -1 on simulators/unsupported devices
        const clamped = batteryLevel < 0 ? 1 : batteryLevel;
        const percent = Math.round(clamped * 100);
        const charging = batteryState === 'charging' || batteryState === 'full';
        setLevel(percent);
        setIsCharging(charging);
        setIsFull(batteryState === 'full');
        if (Platform.OS === 'android') {
          const active = monitoring && !charging;
          const next =
            batteryLevel < 0
              ? null
              : await NativeModules.NativeSettings?.getBatteryForecast?.(
                  percent,
                  active,
                );
          if (!mounted.current || id !== requestId.current) {
            return;
          }
          setForecast(next ?? null);
          if (allowRetry && active && next?.previous) {
            retryTimer.current = setTimeout(() => {
              retryTimer.current = null;
              fetchStatus(false);
            }, 400);
          }
        }
      } catch {
        // Silently handle — battery info may be unavailable in simulator
      }
    },
    [monitoring],
  );

  const refresh = useCallback(async () => {
    setRefreshing(true);
    await fetchStatus(false);
    if (mounted.current) {
      setRefreshing(false);
    }
  }, [fetchStatus]);

  useEffect(() => {
    mounted.current = true;
    fetchStatus(false);

    // Refresh when app comes to foreground
    const appStateSub = AppState.addEventListener('change', state => {
      if (state === 'active') {
        fetchStatus(false);
      }
    });

    // Instant update when charger is connected/disconnected
    const emitter = new NativeEventEmitter(NativeModules.RNDeviceInfo);
    const powerSub = emitter.addListener(
      'RNDeviceInfo_powerStateDidChange',
      () => fetchStatus(false),
    );

    const levelSub =
      Platform.OS === 'android'
        ? emitter.addListener('RNDeviceInfo_batteryLevelDidChange', () =>
            fetchStatus(true),
          )
        : null;
    const interval = levelSub ? null : setInterval(() => fetchStatus(false), 30_000);

    return () => {
      mounted.current = false;
      if (retryTimer.current) {
        clearTimeout(retryTimer.current);
        retryTimer.current = null;
      }
      appStateSub.remove();
      powerSub.remove();
      levelSub?.remove();
      if (interval) {
        clearInterval(interval);
      }
    };
  }, [fetchStatus]);

  return {
    level,
    isCharging,
    isFull,
    refreshing,
    refresh,
    forecast:
      forecast?.level === level &&
      (forecast.previous || (monitoring && !isCharging))
        ? forecast
        : null,
  };
}
