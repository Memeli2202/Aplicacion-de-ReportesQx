import { useEffect } from 'react';
import { ActivityIndicator, AppState, View } from 'react-native';
import { Redirect, Stack } from 'expo-router';
import { useSesion } from '@/lib/sesion';
import { subirTodo } from '@/lib/cola';
import { Bloqueo } from '@/componentes/Bloqueo';
import { colores } from '@/componentes/estilos';

/** Pantallas que requieren sesión. Sin sesión, va al inicio de sesión. */
export default function LayoutApp() {
  const { cargando, sesion, recienEntro } = useSesion();

  // Reintenta lo pendiente al entrar y cada vez que la app vuelve a primer plano
  useEffect(() => {
    if (!sesion) return;
    subirTodo().catch(() => {});
    const sub = AppState.addEventListener('change', (estado) => {
      if (estado === 'active') subirTodo().catch(() => {});
    });
    return () => sub.remove();
  }, [sesion]);

  if (cargando) {
    return (
      <View style={{ flex: 1, justifyContent: 'center', backgroundColor: colores.fondo }}>
        <ActivityIndicator size="large" color={colores.primario} />
      </View>
    );
  }
  if (!sesion) return <Redirect href="/login" />;

  return (
    <Bloqueo recienEntro={recienEntro}>
      <Stack
        screenOptions={{
          headerStyle: { backgroundColor: colores.primario },
          headerTintColor: '#FFFFFF',
          headerTitleStyle: { fontWeight: '600' },
          headerBackTitle: 'Atrás',
        }}
      >
        <Stack.Screen name="index" options={{ title: 'Pacientes' }} />
        <Stack.Screen name="nuevo-paciente" options={{ title: 'Nuevo paciente' }} />
        <Stack.Screen name="paciente/[id]" options={{ title: 'Paciente' }} />
        <Stack.Screen name="editar-paciente/[id]" options={{ title: 'Doctor y seguro' }} />
        <Stack.Screen name="documento/[id]" options={{ title: 'Documento' }} />
        <Stack.Screen name="agregar/[pacienteId]" options={{ title: 'Agregar documento' }} />
        <Stack.Screen name="exportar/[pacienteId]" options={{ title: 'Exportar PDF' }} />
        <Stack.Screen name="subidos" options={{ title: 'Subidos hoy' }} />
      </Stack>
    </Bloqueo>
  );
}
