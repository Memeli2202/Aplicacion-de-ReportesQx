import { useCallback, useEffect, useRef, useState, type ReactNode } from 'react';
import { AppState, Text, View } from 'react-native';
import * as LocalAuthentication from 'expo-local-authentication';
import { MINUTOS_BLOQUEO } from '@/config';
import { Boton } from './Boton';
import { colores, estilos } from './estilos';

/**
 * Pide huella, Face ID o el PIN del teléfono:
 *  - al abrir la app con una sesión guardada, y
 *  - al volver después de MINUTOS_BLOQUEO minutos en segundo plano.
 * Si el teléfono no tiene ningún bloqueo configurado, no se puede pedir nada
 * y la app no se bloquea (se avisa una vez).
 */
export function Bloqueo({ children, recienEntro }: { children: ReactNode; recienEntro: boolean }) {
  const [bloqueado, setBloqueado] = useState(!recienEntro);
  const [sinBloqueo, setSinBloqueo] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const enFondoDesde = useRef<number | null>(null);

  const desbloquear = useCallback(async () => {
    setError(null);
    const nivel = await LocalAuthentication.getEnrolledLevelAsync();
    if (nivel === LocalAuthentication.SecurityLevel.NONE) {
      setSinBloqueo(true);
      setBloqueado(false);
      return;
    }
    const resultado = await LocalAuthentication.authenticateAsync({
      promptMessage: 'Desbloquear Doctor Helper',
      cancelLabel: 'Cancelar',
    });
    if (resultado.success) {
      setBloqueado(false);
    } else if (resultado.error !== 'user_cancel' && resultado.error !== 'system_cancel') {
      setError('No se pudo verificar. Intente de nuevo.');
    }
  }, []);

  useEffect(() => {
    if (bloqueado) desbloquear();
    const sub = AppState.addEventListener('change', (estado) => {
      if (estado === 'background') {
        enFondoDesde.current = Date.now();
      } else if (estado === 'active' && enFondoDesde.current !== null) {
        const minutos = (Date.now() - enFondoDesde.current) / 60000;
        enFondoDesde.current = null;
        if (minutos >= MINUTOS_BLOQUEO) {
          setBloqueado(true);
          desbloquear();
        }
      }
    });
    return () => sub.remove();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  if (bloqueado) {
    return (
      <View style={[estilos.pantalla, { justifyContent: 'center', padding: 24, gap: 16 }]}>
        <Text style={[estilos.titulo, { textAlign: 'center' }]}>Doctor Helper está bloqueado</Text>
        <Text style={[estilos.textoSuave, { textAlign: 'center' }]}>
          Use su huella, Face ID o el PIN del teléfono para continuar.
        </Text>
        {error && <Text style={[estilos.error, { textAlign: 'center' }]}>{error}</Text>}
        <Boton titulo="Desbloquear" onPress={desbloquear} />
      </View>
    );
  }

  return (
    <>
      {sinBloqueo && (
        <Text
          onPress={() => setSinBloqueo(false)}
          style={{ backgroundColor: colores.aviso, color: '#fff', padding: 10, fontSize: 13 }}
        >
          Este teléfono no tiene PIN ni huella. Configure uno en Ajustes para proteger los datos de los pacientes. (Tocar para cerrar)
        </Text>
      )}
      {children}
    </>
  );
}
