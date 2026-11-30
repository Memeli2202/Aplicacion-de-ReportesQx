import * as SecureStore from 'expo-secure-store';

/**
 * Almacén de la sesión de Supabase en el llavero del teléfono (Keychain en
 * iOS, Keystore en Android), nunca en almacenamiento normal.
 *
 * SecureStore no acepta valores grandes de forma fiable (la sesión de
 * Supabase pasa de 2 KB), así que el valor se guarda en trozos:
 *   clave        -> número de trozos
 *   clave.0, .1… -> el texto
 */
const TAMANO_TROZO = 1800;
const OPCIONES: SecureStore.SecureStoreOptions = {
  keychainAccessible: SecureStore.WHEN_UNLOCKED_THIS_DEVICE_ONLY,
};

function claveSegura(clave: string): string {
  // SecureStore solo acepta letras, dígitos, ".", "-" y "_"
  return clave.replace(/[^A-Za-z0-9._-]/g, '_');
}

export const almacenSeguro = {
  async getItem(clave: string): Promise<string | null> {
    const base = claveSegura(clave);
    const cuantos = await SecureStore.getItemAsync(base, OPCIONES);
    if (cuantos === null) return null;
    const n = parseInt(cuantos, 10);
    if (!Number.isFinite(n) || n < 0) return null;
    let texto = '';
    for (let i = 0; i < n; i++) {
      const trozo = await SecureStore.getItemAsync(`${base}.${i}`, OPCIONES);
      if (trozo === null) return null; // incompleto: como si no hubiera sesión
      texto += trozo;
    }
    return texto;
  },

  async setItem(clave: string, valor: string): Promise<void> {
    const base = claveSegura(clave);
    await this.removeItem(clave);
    const trozos: string[] = [];
    for (let i = 0; i < valor.length; i += TAMANO_TROZO) {
      trozos.push(valor.slice(i, i + TAMANO_TROZO));
    }
    for (let i = 0; i < trozos.length; i++) {
      await SecureStore.setItemAsync(`${base}.${i}`, trozos[i], OPCIONES);
    }
    await SecureStore.setItemAsync(base, String(trozos.length), OPCIONES);
  },

  async removeItem(clave: string): Promise<void> {
    const base = claveSegura(clave);
    const cuantos = await SecureStore.getItemAsync(base, OPCIONES);
    const n = cuantos === null ? 0 : parseInt(cuantos, 10) || 0;
    await SecureStore.deleteItemAsync(base, OPCIONES);
    for (let i = 0; i < n; i++) {
      await SecureStore.deleteItemAsync(`${base}.${i}`, OPCIONES);
    }
  },
};
