import { Pressable, Text } from 'react-native';
import type { Paciente } from '@/lib/pacientes';
import { etiqueta, paraMostrar } from '@/lib/documento';
import { estilos } from './estilos';

export function FilaPaciente({ paciente, onPress }: { paciente: Paciente; onPress: () => void }) {
  return (
    <Pressable onPress={onPress} style={({ pressed }) => [estilos.tarjeta, { opacity: pressed ? 0.7 : 1 }]}>
      <Text style={estilos.subtitulo}>{paciente.nombre || '(sin nombre)'}</Text>
      <Text style={estilos.textoSuave}>
        {paciente.documento
          ? `${etiqueta(paciente.tipoDocumento)}: ${paraMostrar(paciente.tipoDocumento, paciente.documento)}`
          : 'Sin documento'}
      </Text>
    </Pressable>
  );
}
