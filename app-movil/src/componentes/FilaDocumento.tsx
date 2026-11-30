import { Pressable, Text, View } from 'react-native';
import type { ResumenDocumento } from '@/lib/documentos';
import { mostrarFecha, mostrarFechaHora } from '@/lib/fecha';
import { colores, estilos } from './estilos';

interface Props {
  documento: ResumenDocumento;
  mostrarPaciente?: boolean;
  onBorrar?: () => void;
  onExportar?: () => void;
}

export function FilaDocumento({ documento: d, mostrarPaciente, onBorrar, onExportar }: Props) {
  return (
    <View style={[estilos.tarjeta, { gap: 2 }]}>
      <View style={[estilos.fila, { justifyContent: 'space-between' }]}>
        <Text style={[estilos.subtitulo, { flex: 1 }]}>{d.titulo}</Text>
        <Text style={estilos.textoSuave}>{d.tipo === 'imagen' ? 'Fotos' : 'Documento'}</Text>
      </View>
      {mostrarPaciente && <Text style={estilos.texto}>{d.pacienteNombre}</Text>}
      <Text style={estilos.textoSuave}>
        {d.fechaEstudio ? `Estudio del ${mostrarFecha(d.fechaEstudio)} · ` : ''}
        {d.paginas} {d.paginas === 1 ? 'archivo' : 'archivos'}
      </Text>
      {d.descripcion !== '' && <Text style={estilos.texto}>{d.descripcion}</Text>}
      <View style={[estilos.fila, { justifyContent: 'space-between' }]}>
        <Text style={estilos.textoSuave}>Subido {mostrarFechaHora(d.creadoEn)}</Text>
        {onExportar && (
          <Pressable onPress={onExportar} hitSlop={10}>
            <Text style={{ color: colores.primario }}>Exportar</Text>
          </Pressable>
        )}
        {onBorrar && (
          <Pressable onPress={onBorrar} hitSlop={10}>
            <Text style={{ color: colores.error }}>Borrar</Text>
          </Pressable>
        )}
      </View>
    </View>
  );
}
