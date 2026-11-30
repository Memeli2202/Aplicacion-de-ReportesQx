import { useCallback, useEffect, useRef, useState } from 'react';
import { ActivityIndicator, Alert, FlatList, Pressable, Text, TextInput, View } from 'react-native';
import { Stack, router, useFocusEffect } from 'expo-router';
import { useSesion } from '@/lib/sesion';
import { buscarPacientes, type Paciente } from '@/lib/pacientes';
import { listarPendientes } from '@/lib/cola';
import { mensajeDeError } from '@/lib/supabase';
import { FilaPaciente } from '@/componentes/FilaPaciente';
import { Boton } from '@/componentes/Boton';
import { colores, estilos } from '@/componentes/estilos';

/** Pantalla principal: buscar paciente por nombre o documento. */
export default function PantallaPacientes() {
  const { perfil, doctores, cerrarSesion } = useSesion();
  const [texto, setTexto] = useState('');
  const [resultados, setResultados] = useState<Paciente[]>([]);
  const [buscando, setBuscando] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [pendientes, setPendientes] = useState(0);
  const consultaActual = useRef(0);

  // Búsqueda mientras escribe, con una pausa de 300 ms
  useEffect(() => {
    const numero = ++consultaActual.current;
    if (texto.trim().length < 2) {
      setResultados([]);
      setBuscando(false);
      return;
    }
    setBuscando(true);
    const espera = setTimeout(async () => {
      try {
        const lista = await buscarPacientes(texto);
        if (numero === consultaActual.current) {
          setResultados(lista);
          setError(null);
        }
      } catch (e) {
        if (numero === consultaActual.current) setError(mensajeDeError(e));
      } finally {
        if (numero === consultaActual.current) setBuscando(false);
      }
    }, 300);
    return () => clearTimeout(espera);
  }, [texto]);

  useFocusEffect(
    useCallback(() => {
      setPendientes(listarPendientes().length);
    }, []),
  );

  const salir = () => {
    const hay = listarPendientes().length;
    Alert.alert(
      'Cerrar sesión',
      hay > 0
        ? `Hay ${hay} documento(s) sin subir. Si cierra la sesión se borrarán de este teléfono.`
        : '¿Desea cerrar la sesión?',
      [
        { text: 'Cancelar', style: 'cancel' },
        { text: 'Cerrar sesión', style: 'destructive', onPress: () => cerrarSesion() },
      ],
    );
  };

  return (
    <View style={estilos.pantalla}>
      <Stack.Screen
        options={{
          headerRight: () => (
            <Pressable onPress={() => router.push('/subidos')} hitSlop={10}>
              <Text style={{ color: '#fff', fontSize: 16 }}>Subidos hoy</Text>
            </Pressable>
          ),
        }}
      />
      <View style={estilos.contenido}>
        {perfil?.rol === 'secretaria' && doctores.length === 0 && (
          <Text style={[estilos.tarjeta, { color: colores.aviso }]}>
            Todavía no tiene doctores asignados. Pida a la administradora que la asigne antes de subir documentos.
          </Text>
        )}
        {pendientes > 0 && (
          <Pressable onPress={() => router.push('/subidos')}>
            <Text style={[estilos.tarjeta, { color: colores.aviso }]}>
              {pendientes} documento(s) esperando subir. Tocar para ver.
            </Text>
          </Pressable>
        )}

        <TextInput
          style={estilos.campo}
          value={texto}
          onChangeText={setTexto}
          placeholder="Buscar por nombre, cédula o pasaporte"
          autoCorrect={false}
          clearButtonMode="while-editing"
          returnKeyType="search"
        />
        {error && <Text style={estilos.error}>{error}</Text>}
        <Boton titulo="Nuevo paciente" tipo="secundario" onPress={() => router.push('/nuevo-paciente')} />
      </View>

      <FlatList
        data={resultados}
        keyExtractor={(p) => p.id}
        contentContainerStyle={{ paddingHorizontal: 16, paddingBottom: 16, gap: 8 }}
        keyboardShouldPersistTaps="handled"
        renderItem={({ item }) => (
          <FilaPaciente paciente={item} onPress={() => router.push(`/paciente/${item.id}`)} />
        )}
        ListEmptyComponent={
          buscando ? (
            <ActivityIndicator color={colores.primario} />
          ) : texto.trim().length >= 2 ? (
            <Text style={[estilos.textoSuave, { textAlign: 'center' }]}>
              No se encontró ningún paciente. Puede crearlo con "Nuevo paciente".
            </Text>
          ) : (
            <Text style={[estilos.textoSuave, { textAlign: 'center' }]}>Escriba al menos 2 letras o números.</Text>
          )
        }
        ListFooterComponent={
          <View style={{ marginTop: 32, alignItems: 'center', gap: 6 }}>
            <Text style={estilos.textoSuave}>
              {perfil?.nombre} · {perfil?.rol === 'secretaria' ? 'Secretaria' : perfil?.rol === 'admin' ? 'Administradora' : 'Doctor'}
            </Text>
            <Pressable onPress={salir} hitSlop={10}>
              <Text style={{ color: colores.error, fontSize: 15 }}>Cerrar sesión</Text>
            </Pressable>
          </View>
        }
      />
    </View>
  );
}
