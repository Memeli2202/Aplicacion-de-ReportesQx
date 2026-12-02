import { useCallback, useState } from 'react';
import { ActivityIndicator, FlatList, Pressable, RefreshControl, Text, View } from 'react-native';
import { Stack, router, useFocusEffect, useLocalSearchParams } from 'expo-router';
import { obtenerPaciente, type Paciente } from '@/lib/pacientes';
import { documentosDelPaciente, type ResumenDocumento } from '@/lib/documentos';
import { etiqueta, paraMostrar } from '@/lib/documento';
import { mensajeDeError } from '@/lib/supabase';
import { useSesion } from '@/lib/sesion';
import { puedeBorrar } from '@/lib/permisos';
import { confirmarBorrado } from '@/componentes/confirmarBorrado';
import { FilaDocumento } from '@/componentes/FilaDocumento';
import { Boton } from '@/componentes/Boton';
import { colores, estilos } from '@/componentes/estilos';

/** Ficha del paciente: sus datos y los documentos que este usuario puede ver. */
export default function PantallaPaciente() {
  const { id } = useLocalSearchParams<{ id: string }>();
  const { perfil, doctores } = useSesion();
  const [paciente, setPaciente] = useState<Paciente | null>(null);
  const [documentos, setDocumentos] = useState<ResumenDocumento[]>([]);
  const [cargando, setCargando] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const cargar = useCallback(async () => {
    setCargando(true);
    try {
      const [p, docs] = await Promise.all([obtenerPaciente(id), documentosDelPaciente(id)]);
      setPaciente(p);
      setDocumentos(docs);
      setError(p ? null : 'No se encontró el paciente.');
    } catch (e) {
      setError(mensajeDeError(e));
    } finally {
      setCargando(false);
    }
  }, [id]);

  useFocusEffect(
    useCallback(() => {
      cargar();
    }, [cargar]),
  );

  const puedeSubir = perfil?.rol !== 'secretaria' || doctores.length > 0;

  return (
    <View style={estilos.pantalla}>
      <Stack.Screen options={{ title: paciente?.nombre || 'Paciente' }} />
      <FlatList
        data={documentos}
        keyExtractor={(d) => d.id}
        contentContainerStyle={[estilos.contenido, { paddingBottom: 32 }]}
        refreshControl={<RefreshControl refreshing={cargando && paciente !== null} onRefresh={cargar} />}
        ListHeaderComponent={
          <View style={{ gap: 12 }}>
            {paciente && (
              <View style={estilos.tarjeta}>
                <Text style={estilos.titulo}>{paciente.nombre}</Text>
                <Text style={estilos.textoSuave}>
                  {paciente.documento
                    ? `${etiqueta(paciente.tipoDocumento)}: ${paraMostrar(paciente.tipoDocumento, paciente.documento)}`
                    : 'Sin documento'}
                </Text>
                <Text style={[estilos.texto, { marginTop: 8 }]}>
                  Doctor: {paciente.doctorId ? paciente.doctorNombre || 'Otro doctor' : 'Sin asignar'}
                </Text>
                <Text style={estilos.texto}>ARS: {paciente.ars || '—'}</Text>
                <Text style={estilos.texto}>Número de asegurado: {paciente.numeroAsegurado || '—'}</Text>
                <Pressable onPress={() => router.push(`/editar-paciente/${paciente.id}`)} style={{ marginTop: 8 }}>
                  <Text style={{ color: colores.primario, fontWeight: '600', fontSize: 15 }}>
                    Cambiar doctor o seguro
                  </Text>
                </Pressable>
              </View>
            )}
            {error && <Text style={estilos.error}>{error}</Text>}
            {paciente && (
              <Boton
                titulo="Agregar documento"
                onPress={() => router.push(`/agregar/${paciente.id}`)}
                deshabilitado={!puedeSubir}
              />
            )}
            {documentos.length > 0 && (
              <Boton
                titulo="Exportar PDF"
                tipo="secundario"
                onPress={() => router.push(`/exportar/${id}`)}
              />
            )}
            {!puedeSubir && (
              <Text style={{ color: colores.aviso }}>No tiene doctores asignados todavía.</Text>
            )}
            <Text style={[estilos.subtitulo, { marginTop: 8 }]}>Documentos</Text>
          </View>
        }
        renderItem={({ item }) => (
          <FilaDocumento
            documento={item}
            onExportar={() => router.push({ pathname: '/exportar/[pacienteId]', params: { pacienteId: id, doc: item.id } })}
            onVer={() => router.push(`/documento/${item.id}`)}
            onBorrar={
              perfil && puedeBorrar(item, { ...perfil, doctores: doctores.map((x) => x.id) })
                ? () => confirmarBorrado(item, cargar)
                : undefined
            }
          />
        )}
        ItemSeparatorComponent={() => <View style={{ height: 8 }} />}
        ListEmptyComponent={
          cargando ? (
            <ActivityIndicator color={colores.primario} />
          ) : (
            <Text style={estilos.textoSuave}>Este paciente no tiene documentos todavía.</Text>
          )
        }
      />
    </View>
  );
}
