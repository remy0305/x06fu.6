import { Stack } from 'expo-router';
import { SafeAreaProvider } from 'react-native-safe-area-context';
import { colors } from '../ui';

export default function Layout() {
  return <SafeAreaProvider><Stack screenOptions={{headerShown: false, contentStyle: {backgroundColor: colors.ocean}}}/></SafeAreaProvider>;
}
