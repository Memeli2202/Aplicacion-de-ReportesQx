import { useCallback, useState } from 'react';
import { Alert, RefreshControl, ScrollView, Text, View } from 'react-native';
import { useFocusEffect } from 'expo-router';
import { useSesion } from '@/lib/sesion';
import { borrarDocumento, sePuedeBorrar, subidosHoy, type ResumenDocumento } from '@/lib/documentos';
import { descartarPendiente, listarPendientes, subirTodo, type Pendiente } from '@/lib/cola';
import { mostrarFechaHora } from '@/lib/fecha';
import { mensajeDeError } from '@/lib/supabase';
import { FilaDocumento } from '@/componentes/FilaDocumento';
import { Boton } from '@/componentes/Boton';
import { colores, estilos } from '@/componentes/estilos';

/**
 * Lo que este usuario subió hoy, y lo que todavía espera en el teléfono
 * (sin internet o con error), con opción de reintentar o descartar.
 */
export default function PantallaSubidos() {
  const { sesion } = useSesion();
  const [pendientes, setPendientes] = useState<Pendiente[]>([]);
  const [subidos, setSubidos] = useState<ResumenDocumento[]>([]);
  const [cargando, setCargando] = useState(false);
  const [reintentando, setReintentando] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const cargar = useCallback(async () => {
    if (!sesion) return;
    setCargando(true);
    setPendientes(listarPendientes());
    try {
      setSubidos(await subidosHoy(sesion.user.id));
      setError(null);
    } catch (e) {
      setError(mensajeDeError(e));
    } finally {
      setCargando(false);
    }
  }, [sesion]);

  useFocusEffect(
    useCallback(() => {
      cargar();
    }, [cargar]),
  );

  const reintentar = async () => {
    setReintentando(true);
    const quedan = await subirTodo();
    setReintentando(false);
    await cargar();
    if (quedan > 0) Alert.alert('Todavía hay pendientes', 'Revise el internet e intente de nuevo.');
  };

  const descartar = (p: Pendiente) => {
    Alert.alert('Descartar documento', `"${p.titulo}" de ${p.pacienteNombre} se borrará de este teléfono sin subirse.`, [
      { text: 'Cancelar', style: 'cancel' },
      {
        text: 'Descartar',
        style: 'destructive',
        onPress: async () => {
          try {
            await descartarPendiente(p);
          } catch (e) {
            Alert.alert('Error', mensajeDeError(e));
          }
          cargar();
        },
      },
    ]);
  };

  const borrar = (d: ResumenDocumento) => {
    Alert.alert('Borrar documento', `¿Borrar "${d.titulo}" de ${d.pacienteNombre}? Los doctores ya no lo verán.`, [
      { text: 'Cancelar', style: 'cancel' },
      {
        text: 'Borrar',
        style: 'destructive',
        onPress: async () => {
          try {
            await borrarDocumento(d.id);
          } catch (e) {
            Alert.alert('No se pudo borrar', mensajeDeError(e));
          }
          cargar();
        },
      },
    ]);
  };

  return (
    <ScrollView
      style={estilos.pantalla}
      contentContainerStyle={estilos.contenido}
      refreshControl={<RefreshControl refreshing={cargando} onRefresh={cargar} />}
    >
      {pendientes.length > 0 && (
        <View style={{ gap: 8 }}>
          <Text style={[estilos.subtitulo, { color: colores.aviso }]}>Esperando subir ({pendientes.length})</Text>
          {pendientes.map((p) => (
            <View key={p.id} style={[estilos.tarjeta, { gap: 4 }]}>
              <Text style={estilos.subtitulo}>{p.titulo}</Text>
              <Text style={estilos.texto}>
                {p.pacienteNombre} · para {p.doctorNombre}
              </Text>
              <Text style={estilos.textoSuave}>
                {p.archivos.length} archivo(s) · guardado {mostrarFechaHora(p.creadoEn)}
              </Text>
              {p.ultimoError && <Text style={estilos.error}>{p.ultimoError}</Text>}
              <Text onPress={() => descartar(p)} style={{ color: colores.error, alignSelf: 'flex-end' }}>
                Descartar
              </Text>
            </View>
          ))}
          <Boton titulo="Reintentar ahora" onPress={reintentar} cargando={reintentando} />
        </View>
      )}

      <Text style={[estilos.subtitulo, { marginTop: 8 }]}>Subidos hoy ({subidos.length})</Text>
      {error && <Text style={estilos.error}>{error}</Text>}
      {subidos.length === 0 && !cargando && <Text style={estilos.textoSuave}>Todavía no ha subido nada hoy.</Text>}
      {subidos.map((d) => (
        <FilaDocumento
          key={d.id}
          documento={d}
          mostrarPaciente
          onBorrar={sesion && sePuedeBorrar(d, sesion.user.id) ? () => borrar(d) : undefined}
        />
      ))}
      <Text style={[estilos.textoSuave, { marginTop: 8 }]}>
        Puede borrar lo que subió durante 24 horas, por si se equivocó de paciente o de foto.
      </Text>
    </ScrollView>
  );
}
