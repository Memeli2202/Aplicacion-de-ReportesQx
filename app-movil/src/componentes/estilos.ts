import { StyleSheet } from 'react-native';

/** Colores y estilos compartidos por todas las pantallas. */
export const colores = {
  primario: '#2F6FB2',
  primarioOscuro: '#245789',
  fondo: '#F4F6F9',
  tarjeta: '#FFFFFF',
  texto: '#1F2933',
  textoSuave: '#616E7C',
  borde: '#D9E0E7',
  error: '#C62828',
  exito: '#2E7D32',
  aviso: '#B26A00',
};

export const estilos = StyleSheet.create({
  pantalla: { flex: 1, backgroundColor: colores.fondo },
  contenido: { padding: 16, gap: 12 },
  titulo: { fontSize: 22, fontWeight: '700', color: colores.texto },
  subtitulo: { fontSize: 16, fontWeight: '600', color: colores.texto },
  texto: { fontSize: 15, color: colores.texto },
  textoSuave: { fontSize: 14, color: colores.textoSuave },
  etiqueta: { fontSize: 14, fontWeight: '600', color: colores.textoSuave, marginBottom: 4 },
  campo: {
    backgroundColor: colores.tarjeta,
    borderWidth: 1,
    borderColor: colores.borde,
    borderRadius: 8,
    paddingHorizontal: 12,
    paddingVertical: 10,
    fontSize: 16,
    color: colores.texto,
  },
  tarjeta: {
    backgroundColor: colores.tarjeta,
    borderRadius: 10,
    padding: 14,
    borderWidth: 1,
    borderColor: colores.borde,
  },
  error: { color: colores.error, fontSize: 14 },
  fila: { flexDirection: 'row', alignItems: 'center', gap: 8 },
});
