import { Pressable, StyleSheet, Text, View } from 'react-native';
import type { ResumenDocumento } from '@/lib/documentos';
import { mostrarFecha, mostrarFechaHora } from '@/lib/fecha';
import { etiquetaMotivo } from '@/lib/nombreArchivo';
import { colores, estilos } from './estilos';

interface Props {
  documento: ResumenDocumento;
  mostrarPaciente?: boolean;
  onBorrar?: () => void;
  onExportar?: () => void;
  /** Abre el documento para verlo (toda la tarjeta se puede tocar). */
  onVer?: () => void;
}

export function FilaDocumento({ documento: d, mostrarPaciente, onBorrar, onExportar, onVer }: Props) {
  return (
      <Pressable
          onPress={onVer}
          disabled={!onVer}
          style={({ pressed }) => [estilos.tarjeta, { gap: 2 }, pressed && { opacity: 0.7 }]}
      >
        <View style={[estilos.fila, { justifyContent: 'space-between' }]}>
          <Text style={[estilos.subtitulo, { flex: 1 }]}>{d.titulo}</Text>
          <Text style={estilos.textoSuave}>{d.tipo === 'imagen' ? 'Fotos' : 'Documento'}</Text>
        </View>
        {mostrarPaciente && <Text style={estilos.texto}>{d.pacienteNombre}</Text>}
        {(d.motivo || d.doctorNombre) && (
            <Text style={[estilos.texto, { color: colores.primario }]}>
              {[etiquetaMotivo(d.motivo), d.doctorNombre].filter(Boolean).join(' · ')}
            </Text>
        )}
        <Text style={estilos.textoSuave}>
          {d.fechaEstudio ? `Estudio del ${mostrarFecha(d.fechaEstudio)} · ` : ''}
          {d.paginas} {d.paginas === 1 ? 'archivo' : 'archivos'}
        </Text>
        {d.descripcion !== '' && <Text style={estilos.texto}>{d.descripcion}</Text>}
        <Text style={estilos.textoSuave}>Subido {mostrarFechaHora(d.creadoEn)}</Text>
        {(onVer || onExportar || onBorrar) && (
            // Acciones en su propia fila, a la derecha; si no caben, bajan de línea
            <View style={s.acciones}>
              {onVer && (
                  <Pressable onPress={onVer} hitSlop={10}>
                    <Text style={[s.accion, { color: colores.primario, fontWeight: '600' }]}>Ver</Text>
                  </Pressable>
              )}
              {onExportar && (
                  <Pressable onPress={onExportar} hitSlop={10}>
                    <Text style={[s.accion, { color: colores.primario }]}>Exportar</Text>
                  </Pressable>
              )}
              {onBorrar && (
                  <Pressable onPress={onBorrar} hitSlop={10}>
                    <Text style={[s.accion, { color: colores.error }]}>Borrar</Text>
                  </Pressable>
              )}
            </View>
        )}
      </Pressable>
  );
}

const s = StyleSheet.create({
  acciones: {
    flexDirection: 'row',
    flexWrap: 'wrap',
    justifyContent: 'flex-end',
    columnGap: 20,
    rowGap: 8,
    marginTop: 6,
  },
  accion: { fontSize: 15 },
});
