import { ActivityIndicator, Pressable, StyleSheet, Text, type ViewStyle } from 'react-native';
import { colores } from './estilos';

interface Props {
  titulo: string;
  onPress: () => void;
  tipo?: 'primario' | 'secundario' | 'peligro';
  deshabilitado?: boolean;
  cargando?: boolean;
  estilo?: ViewStyle;
}

/** Botón grande y fácil de tocar. */
export function Boton({ titulo, onPress, tipo = 'primario', deshabilitado, cargando, estilo }: Props) {
  const inactivo = deshabilitado || cargando;
  const fondo = tipo === 'primario' ? colores.primario : tipo === 'peligro' ? colores.error : colores.tarjeta;
  const colorTexto = tipo === 'secundario' ? colores.primario : '#FFFFFF';
  return (
    <Pressable
      accessibilityRole="button"
      onPress={onPress}
      disabled={inactivo}
      style={({ pressed }) => [
        s.boton,
        { backgroundColor: fondo, opacity: inactivo ? 0.5 : pressed ? 0.8 : 1 },
        tipo === 'secundario' && s.secundario,
        estilo,
      ]}
    >
      {cargando ? <ActivityIndicator color={colorTexto} /> : <Text style={[s.texto, { color: colorTexto }]}>{titulo}</Text>}
    </Pressable>
  );
}

const s = StyleSheet.create({
  boton: { borderRadius: 10, paddingVertical: 14, paddingHorizontal: 16, alignItems: 'center', justifyContent: 'center' },
  secundario: { borderWidth: 1.5, borderColor: colores.primario },
  texto: { fontSize: 16, fontWeight: '600' },
});
