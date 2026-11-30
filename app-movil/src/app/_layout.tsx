import { useEffect } from 'react';
import { Platform } from 'react-native';
import { Stack } from 'expo-router';
import { StatusBar } from 'expo-status-bar';
import { SafeAreaProvider } from 'react-native-safe-area-context';
import * as ScreenCapture from 'expo-screen-capture';
import { ProveedorSesion } from '@/lib/sesion';

/**
 * Raíz de la app. Aquí se protege la pantalla:
 *  - Android: no se permiten capturas y la vista previa de apps recientes sale en blanco.
 *  - iOS: se bloquea la grabación de pantalla y la vista previa del selector de apps sale borrosa.
 */
export default function Raiz() {
  ScreenCapture.usePreventScreenCapture();

  useEffect(() => {
    if (Platform.OS === 'ios') {
      ScreenCapture.enableAppSwitcherProtectionAsync(0.9).catch(() => {});
    }
  }, []);

  return (
    <SafeAreaProvider>
      <ProveedorSesion>
        <StatusBar style="dark" />
        <Stack screenOptions={{ headerShown: false }} />
      </ProveedorSesion>
    </SafeAreaProvider>
  );
}
