import { useCallback, useEffect, useRef, useState } from 'react';
import { ActivityIndicator, Alert, Image, Pressable, ScrollView, StyleSheet, Text, TextInput, View } from 'react-native';
import { Stack, router, useLocalSearchParams } from 'expo-router';
import { CameraView } from 'expo-camera';
import * as DocumentPicker from 'expo-document-picker';
import { useSesion } from '@/lib/sesion';
import { obtenerPaciente, type Paciente } from '@/lib/pacientes';
import { encolar, subirPendiente } from '@/lib/cola';
import { borrarSinError, prepararImagen } from '@/lib/imagenes';
import { aFechaIso, mascaraFecha } from '@/lib/fecha';
import { mensajeDeError } from '@/lib/supabase';
import { MAX_PAGINAS } from '@/config';
import { MOTIVOS, etiquetaMotivo, nombreDocumento, type Motivo } from '@/lib/nombreArchivo';
import { Camara } from '@/componentes/Camara';
import { Boton } from '@/componentes/Boton';
import { colores, estilos } from '@/componentes/estilos';

type Origen = 'foto' | 'escaneo' | 'pdf';

interface Pagina {
  uri: string;
  tipoMime: 'image/jpeg' | 'application/pdf';
  origen: Origen;
  nombre?: string; // nombre del PDF elegido
}

const SUGERENCIAS = [
  'Sonografía',
  'Rayos X',
  'Mamografía',
  'Resonancia',
  'Tomografía',
  'Hemograma',
  'Perfil hormonal',
  'Papanicolau',
  'Examen de orina',
  'Biopsia',
];

/**
 * Agregar un documento a un paciente: fotos, páginas escaneadas o un PDF,
 * con título, fecha del estudio y descripción. Al subir se guarda primero en
 * la cola del teléfono, así nada se pierde si falla el internet.
 */
export default function PantallaAgregar() {
  const { pacienteId } = useLocalSearchParams<{ pacienteId: string }>();
  const { doctores } = useSesion();
  const [paciente, setPaciente] = useState<Paciente | null>(null);
  const [doctorId, setDoctorId] = useState<string | null>(doctores.length === 1 ? doctores[0].id : null);
  const [motivo, setMotivo] = useState<Motivo | null>(null);
  const [paginas, setPaginas] = useState<Pagina[]>([]);
  const [titulo, setTitulo] = useState('');
  const [fecha, setFecha] = useState('');
  const [descripcion, setDescripcion] = useState('');
  const [camaraVisible, setCamaraVisible] = useState(false);
  const [procesando, setProcesando] = useState(false);
  const [subiendo, setSubiendo] = useState(false);
  const [error, setError] = useState<string | null>(null);

  // Para borrar los temporales si sale sin subir
  const paginasRef = useRef<Pagina[]>([]);
  const enviado = useRef(false);
  paginasRef.current = paginas;
  useEffect(
    () => () => {
      if (!enviado.current) paginasRef.current.forEach((p) => borrarSinError(p.uri));
    },
    [],
  );

  useEffect(() => {
    obtenerPaciente(pacienteId)
      .then((p) => {
        setPaciente(p);
        // Si el paciente tiene doctor y es uno de los míos, ya queda elegido
        if (p?.doctorId && doctores.some((d) => d.id === p.doctorId)) {
          setDoctorId((actual) => actual ?? p.doctorId);
        }
      })
      .catch((e) => setError(mensajeDeError(e)));
  }, [pacienteId]);

  const agregar = (nuevas: Pagina[]) => {
    setPaginas((actuales) => {
      const espacio = MAX_PAGINAS - actuales.length;
      if (nuevas.length > espacio) {
        nuevas.slice(espacio).forEach((p) => borrarSinError(p.uri));
        Alert.alert('Demasiadas páginas', `Un documento puede tener hasta ${MAX_PAGINAS} archivos.`);
      }
      return [...actuales, ...nuevas.slice(0, Math.max(espacio, 0))];
    });
  };

  const alTomarFoto = useCallback(async (uri: string) => {
    try {
      const lista = await prepararImagen(uri);
      agregar([{ uri: lista.uri, tipoMime: 'image/jpeg', origen: 'foto' }]);
    } catch (e) {
      Alert.alert('No se pudo usar la foto', mensajeDeError(e));
    }
  }, []);

  const escanear = async () => {
    setError(null);
    try {
      const resultado = await CameraView.scanDocumentAsync({ quality: 0.9 });
      if (!resultado || resultado.pages.length === 0) return; // canceló
      setProcesando(true);
      const listas: Pagina[] = [];
      for (const uri of resultado.pages) {
        const lista = await prepararImagen(uri);
        listas.push({ uri: lista.uri, tipoMime: 'image/jpeg', origen: 'escaneo' });
      }
      agregar(listas);
    } catch (e) {
      setError(mensajeDeError(e, 'No se pudo abrir el escáner.'));
    } finally {
      setProcesando(false);
    }
  };

  const adjuntarPdf = async () => {
    setError(null);
    const resultado = await DocumentPicker.getDocumentAsync({
      type: 'application/pdf',
      copyToCacheDirectory: true,
      multiple: false,
    });
    if (resultado.canceled || !resultado.assets?.length) return;
    const archivo = resultado.assets[0];
    if ((archivo.size ?? 0) > 15 * 1024 * 1024) {
      borrarSinError(archivo.uri);
      setError('El PDF pasa de 15 MB.');
      return;
    }
    agregar([{ uri: archivo.uri, tipoMime: 'application/pdf', origen: 'pdf', nombre: archivo.name }]);
    if (!titulo) setTitulo(archivo.name.replace(/\.pdf$/i, ''));
  };

  const mover = (i: number, delta: number) => {
    setPaginas((actuales) => {
      const j = i + delta;
      if (j < 0 || j >= actuales.length) return actuales;
      const copia = [...actuales];
      [copia[i], copia[j]] = [copia[j], copia[i]];
      return copia;
    });
  };

  const quitar = (i: number) => {
    setPaginas((actuales) => {
      borrarSinError(actuales[i].uri);
      return actuales.filter((_, k) => k !== i);
    });
  };

  const subir = async () => {
    setError(null);
    const doctor = doctores.find((d) => d.id === doctorId);
    if (!motivo) return setError('Elija si el documento es de consulta o de histeroscopia.');
    if (!doctor) return setError('Elija para qué doctor es el documento.');
    if (paginas.length === 0) return setError('Agregue al menos una foto, página o PDF.');
    if (!titulo.trim()) return setError('Escriba un título (por ejemplo, "Sonografía").');
    let fechaIso: string | null;
    try {
      fechaIso = aFechaIso(fecha);
    } catch (e) {
      return setError((e as Error).message);
    }
    if (!paciente) return setError('No se pudo leer el paciente.');

    setSubiendo(true);
    try {
      const pendiente = encolar({
        pacienteId: paciente.id,
        pacienteNombre: paciente.nombre,
        doctorId: doctor.id,
        doctorNombre: doctor.nombre,
        // Solo fotos = "imagen"; escaneos o PDF = "documento"
        tipo: paginas.every((p) => p.origen === 'foto') ? 'imagen' : 'documento',
        motivo,
        titulo,
        fechaEstudio: fechaIso,
        descripcion,
        paginas: paginas.map((p) => ({ uri: p.uri, tipoMime: p.tipoMime })),
      });
      enviado.current = true;
      const ok = await subirPendiente(pendiente);
      if (ok) {
        Alert.alert('Documento subido', `${pendiente.titulo} quedó en el expediente de ${paciente.nombre}.`);
      } else {
        Alert.alert(
          'Guardado en el teléfono',
          `No se pudo subir ahora (${pendiente.ultimoError}). Se subirá solo cuando haya internet; puede verlo en "Subidos hoy".`,
        );
      }
      router.back();
    } catch (e) {
      setError(mensajeDeError(e, 'No se pudo guardar el documento.'));
    } finally {
      setSubiendo(false);
    }
  };

  const doctorElegido = doctores.find((d) => d.id === doctorId);
  // Para la vista previa del nombre: la fecha del estudio si ya está completa y es válida
  let fechaParaNombre: string | null = null;
  try {
    fechaParaNombre = aFechaIso(fecha);
  } catch {
    // incompleta: se usa la de hoy
  }

  return (
    <>
      <Stack.Screen options={{ title: paciente ? paciente.nombre : 'Agregar documento' }} />
      <ScrollView style={estilos.pantalla} contentContainerStyle={estilos.contenido} keyboardShouldPersistTaps="handled">
        <View>
          <Text style={estilos.etiqueta}>¿Es de consulta o de histeroscopia?</Text>
          <View style={estilos.fila}>
            {MOTIVOS.map((m) => (
              <Pressable
                key={m}
                onPress={() => setMotivo(m)}
                style={[estilos.tarjeta, { flex: 1, padding: 12, alignItems: 'center' }, motivo === m && s.elegido]}
              >
                <Text style={[estilos.texto, motivo === m && { color: colores.primario, fontWeight: '600' }]}>
                  {etiquetaMotivo(m)}
                </Text>
              </Pressable>
            ))}
          </View>
        </View>

        {doctores.length > 0 && (
          <View>
            <Text style={estilos.etiqueta}>{doctores.length > 1 ? '¿Para qué doctor?' : 'Doctor'}</Text>
            <View style={{ gap: 6 }}>
              {doctores.map((d) => (
                <Pressable
                  key={d.id}
                  onPress={() => setDoctorId(d.id)}
                  style={[estilos.tarjeta, { padding: 12 }, doctorId === d.id && s.elegido]}
                >
                  <Text style={[estilos.texto, doctorId === d.id && { color: colores.primario, fontWeight: '600' }]}>
                    {d.nombre}
                  </Text>
                </Pressable>
              ))}
            </View>
          </View>
        )}

        <Text style={estilos.etiqueta}>Fotos y páginas</Text>
        <View style={estilos.fila}>
          <Boton titulo="Escanear" onPress={escanear} estilo={{ flex: 1 }} deshabilitado={procesando} />
          <Boton titulo="Foto" onPress={() => setCamaraVisible(true)} estilo={{ flex: 1 }} deshabilitado={procesando} />
          <Boton titulo="PDF" tipo="secundario" onPress={adjuntarPdf} estilo={{ flex: 1 }} deshabilitado={procesando} />
        </View>
        <Text style={estilos.textoSuave}>
          "Escanear" recorta y endereza hojas (resultados de laboratorio, informes). "Foto" es para placas, pantallas o
          lo que no sea una hoja plana.
        </Text>

        {procesando && <ActivityIndicator color={colores.primario} />}

        {paginas.length > 0 && (
          <ScrollView horizontal contentContainerStyle={{ gap: 10, paddingVertical: 4 }}>
            {paginas.map((p, i) => (
              <View key={p.uri} style={s.miniatura}>
                {p.tipoMime === 'application/pdf' ? (
                  <View style={[s.imagen, s.pdf]}>
                    <Text style={{ fontWeight: '700', color: colores.error }}>PDF</Text>
                    <Text numberOfLines={3} style={[estilos.textoSuave, { fontSize: 11, textAlign: 'center' }]}>
                      {p.nombre}
                    </Text>
                  </View>
                ) : (
                  <Image source={{ uri: p.uri }} style={s.imagen} resizeMode="cover" />
                )}
                <Text style={[estilos.textoSuave, { textAlign: 'center' }]}>{i + 1}</Text>
                <View style={[estilos.fila, { justifyContent: 'space-between' }]}>
                  <Pressable onPress={() => mover(i, -1)} hitSlop={8} disabled={i === 0}>
                    <Text style={[s.accion, i === 0 && { opacity: 0.3 }]}>◀</Text>
                  </Pressable>
                  <Pressable onPress={() => quitar(i)} hitSlop={8}>
                    <Text style={[s.accion, { color: colores.error }]}>✕</Text>
                  </Pressable>
                  <Pressable onPress={() => mover(i, 1)} hitSlop={8} disabled={i === paginas.length - 1}>
                    <Text style={[s.accion, i === paginas.length - 1 && { opacity: 0.3 }]}>▶</Text>
                  </Pressable>
                </View>
              </View>
            ))}
          </ScrollView>
        )}

        <View>
          <Text style={estilos.etiqueta}>Título</Text>
          <TextInput style={estilos.campo} value={titulo} onChangeText={setTitulo} placeholder="Ej.: Sonografía pélvica" />
          <View style={[estilos.fila, { flexWrap: 'wrap', marginTop: 8 }]}>
            {SUGERENCIAS.map((sug) => (
              <Pressable key={sug} onPress={() => setTitulo(sug)} style={[s.chip, titulo === sug && s.elegido]}>
                <Text style={{ color: titulo === sug ? colores.primario : colores.texto }}>{sug}</Text>
              </Pressable>
            ))}
          </View>
        </View>

        <View>
          <Text style={estilos.etiqueta}>Fecha del estudio (opcional)</Text>
          <TextInput
            style={estilos.campo}
            value={fecha}
            onChangeText={(t) => setFecha(mascaraFecha(t))}
            placeholder="dd/mm/aaaa"
            keyboardType="number-pad"
          />
        </View>

        <View>
          <Text style={estilos.etiqueta}>Descripción (opcional)</Text>
          <TextInput
            style={[estilos.campo, { minHeight: 70, textAlignVertical: 'top' }]}
            value={descripcion}
            onChangeText={setDescripcion}
            multiline
            placeholder="Ej.: Laboratorio Amadita, traído por la paciente"
          />
        </View>

        {motivo && doctorElegido && paciente && (
          <Text style={estilos.textoSuave}>
            Nombre del archivo:{' '}
            {nombreDocumento({ motivo, doctor: doctorElegido.nombre, paciente: paciente.nombre, fecha: fechaParaNombre })}
          </Text>
        )}

        {error && <Text style={estilos.error}>{error}</Text>}
        <Boton titulo="Subir" onPress={subir} cargando={subiendo} deshabilitado={procesando} />
      </ScrollView>

      <Camara
        visible={camaraVisible}
        cantidad={paginas.filter((p) => p.origen === 'foto').length}
        onFoto={alTomarFoto}
        onCerrar={() => setCamaraVisible(false)}
      />
    </>
  );
}

const s = StyleSheet.create({
  miniatura: { width: 110, gap: 4 },
  imagen: { width: 110, height: 146, borderRadius: 6, backgroundColor: '#ddd' },
  pdf: { alignItems: 'center', justifyContent: 'center', padding: 6, borderWidth: 1, borderColor: colores.borde },
  accion: { fontSize: 18, color: colores.primario, paddingHorizontal: 6 },
  chip: {
    paddingHorizontal: 12,
    paddingVertical: 6,
    borderRadius: 16,
    borderWidth: 1,
    borderColor: colores.borde,
    backgroundColor: colores.tarjeta,
  },
  elegido: { borderColor: colores.primario, borderWidth: 2 },
});
