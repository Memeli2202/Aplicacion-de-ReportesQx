import 'react-native-url-polyfill/auto';
import { AppState } from 'react-native';
import { createClient } from '@supabase/supabase-js';
import { SUPABASE_PUBLISHABLE_KEY, SUPABASE_URL } from '@/config';
import { almacenSeguro } from './almacenSeguro';

/** Cliente único de Supabase para toda la app. */
export const supabase = createClient(SUPABASE_URL, SUPABASE_PUBLISHABLE_KEY, {
  auth: {
    storage: almacenSeguro,
    autoRefreshToken: true,
    persistSession: true,
    detectSessionInUrl: false,
  },
});

// Renueva el token solo mientras la app está en pantalla (recomendación de
// Supabase para React Native): en segundo plano el sistema congela los timers.
AppState.addEventListener('change', (estado) => {
  if (estado === 'active') {
    supabase.auth.startAutoRefresh();
  } else {
    supabase.auth.stopAutoRefresh();
  }
});

/** Convierte un error de Supabase en un mensaje para mostrar. */
export function mensajeDeError(error: unknown, porDefecto = 'Ocurrió un error'): string {
  if (!error) return porDefecto;
  const e = error as { message?: string };
  const m = e.message ?? String(error);
  if (/network request failed|failed to fetch|network/i.test(m)) {
    return 'Sin conexión. Revise el internet e intente de nuevo.';
  }
  if (/invalid login credentials/i.test(m)) {
    return 'Correo o contraseña incorrectos.';
  }
  if (/email not confirmed/i.test(m)) {
    return 'El correo de esta cuenta no ha sido confirmado.';
  }
  return m || porDefecto;
}
