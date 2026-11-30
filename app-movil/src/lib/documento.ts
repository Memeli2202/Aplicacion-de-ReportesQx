/**
 * Reglas del documento de identidad del paciente, iguales a Documento.java
 * del escritorio:
 *  - Se guarda SIN formato: cédula = 11 dígitos, pasaporte = letras y dígitos
 *    en mayúscula.
 *  - Se muestra con formato: cédula 000-0000000-0.
 */

export type TipoDocumento = 'cedula' | 'pasaporte';

export const LARGO_CEDULA = 11;
export const LARGO_MAX_PASAPORTE = 20;

/** Cualquier cosa que no sea pasaporte se trata como cédula (como en el escritorio). */
export function normalizarTipo(tipo: string | null | undefined): TipoDocumento {
  return tipo === 'pasaporte' ? 'pasaporte' : 'cedula';
}

export function etiqueta(tipo: string | null | undefined): string {
  return tipo === 'pasaporte' ? 'Pasaporte' : 'Cédula';
}

/** El valor tal como se guarda: sin guiones ni espacios. */
export function paraGuardar(tipo: string | null | undefined, texto: string | null | undefined): string {
  if (!texto) return '';
  if (tipo === 'pasaporte') {
    return texto.replace(/[^A-Za-z0-9]/g, '').toUpperCase().slice(0, LARGO_MAX_PASAPORTE);
  }
  return texto.replace(/[^0-9]/g, '').slice(0, LARGO_CEDULA);
}

/**
 * El valor como lo lee la gente. En la cédula los guiones aparecen mientras
 * se escribe (001, 001-1, 001-1234567, 001-1234567-8), así que sirve para el
 * campo de texto y para mostrar valores guardados.
 */
export function paraMostrar(tipo: string | null | undefined, valor: string | null | undefined): string {
  const guardado = paraGuardar(tipo, valor);
  if (tipo === 'pasaporte') return guardado;
  let resultado = '';
  for (let i = 0; i < guardado.length; i++) {
    if (i === 3 || i === 10) resultado += '-';
    resultado += guardado[i];
  }
  return resultado;
}

/** Para listas sin tipo: 11 dígitos exactos = cédula con guiones; lo demás tal cual. */
export function paraMostrarSinTipo(valor: string | null | undefined): string {
  if (valor && /^[0-9]{11}$/.test(valor)) return paraMostrar('cedula', valor);
  return valor ?? '';
}

/** Solo letras y dígitos en minúscula, igual que la columna documento_norm. */
export function sinFormato(texto: string | null | undefined): string {
  return (texto ?? '').replace(/[^A-Za-z0-9]/g, '').toLowerCase();
}

/** ¿El documento está completo para guardarse? Devuelve el error o null. */
export function validar(tipo: TipoDocumento, texto: string): string | null {
  const guardado = paraGuardar(tipo, texto);
  if (guardado === '') return null; // sin documento está permitido
  if (tipo === 'cedula' && guardado.length !== LARGO_CEDULA) {
    return 'La cédula debe tener 11 dígitos';
  }
  return null;
}
