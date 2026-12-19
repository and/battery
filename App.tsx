import {Platform} from 'react-native';
import {needsSetup} from './src/storage/settings';
import Onboarding from './src/screens/Onboarding';
import React, {useEffect, useState} from 'react';
import {SafeAreaProvider} from 'react-native-safe-area-context';
import HomeScreen from './src/screens/HomeScreen';
import {setupNotificationListeners} from './src/services/NotificationService';

function App(): React.JSX.Element {
  const [setup, setSetup] = useState<boolean | null>(
    Platform.OS === 'android' ? null : false,
  );
  useEffect(() => {
    if (Platform.OS === 'android')
      needsSetup()
        .then(setSetup)
        .catch(() => setSetup(false));
    setupNotificationListeners();
  }, []);

  return (
    <SafeAreaProvider>
      {setup === null ? null : setup ? (
        <Onboarding done={() => setSetup(false)} />
      ) : (
        <HomeScreen />
      )}
    </SafeAreaProvider>
  );
}

export default App;
