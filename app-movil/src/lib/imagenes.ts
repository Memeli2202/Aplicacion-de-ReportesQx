import { ImageManipulator, SaveFormat } from 'expo-image-manipulator';
import { File } from 'expo-file-system';
import { CALIDAD_JPEG, LADO_MAXIMO_IMAGEN } from '@/config';

/**
 * Reduce una foto o página escaneada a JPEG con el lado más largo de
 * LADO_MAXIMO_IMAGEN px (unos 300 a 600 KB): el texto de un resultado de
 * laboratorio sigue legible impreso a página completa.
 *
 * Devuelve la URI del archivo nuevo (en caché). El original se borra.
 */
export async function prepararImagen(uri: string): Promise<{ uri: string; ancho: number; alto: number }> {
  const contexto = ImageManipulator.manipulate(uri, {
    maxWidth: LADO_MAXIMO_IMAGEN,
    maxHeight: LADO_MAXIMO_IMAGEN,
  });
  try {
    const imagen = await contexto.renderAsync();
    try {
      const resultado = await imagen.saveAsync({ compress: CALIDAD_JPEG, format: SaveFormat.JPEG });
      borrarSinError(uri);
      return { uri: resultado.uri, ancho: resultado.width, alto: resultado.height };
    } finally {
      imagen.release();
    }
  } finally {
    contexto.release();
  }
}

/** Borra un archivo temporal; si ya no existe, no pasa nada. */
export function borrarSinError(uri: string): void {
  try {
    const archivo = new File(uri);
    if (archivo.exists) archivo.delete();
  } catch {
    // archivo de otra app o ya borrado: se ignora
  }
}
