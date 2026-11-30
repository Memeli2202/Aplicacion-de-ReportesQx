import { supabase } from './supabase';
import { normalizarTipo, paraGuardar, sinFormato, type TipoDocumento } from './documento';

export interface Paciente {
  id: string;
  nombre: string;
  documento: string; // forma guardada, sin guiones; '' si no tiene
  tipoDocumento: TipoDocumento;
}

const COLUMNAS = 'id, nombre, documento, tipo_documento';

function leer(fila: Record<string, unknown>): Paciente {
  return {
    id: fila.id as string,
    nombre: (fila.nombre as string) ?? '',
    documento: (fila.documento as string | null) ?? '',
    tipoDocumento: normalizarTipo(fila.tipo_documento as string | null),
  };
}

/** Quita los caracteres que rompen el filtro "or" de PostgREST (igual que el escritorio). */
function limpiarBusqueda(texto: string): string {
  return texto.trim().replace(/[*,()"\\%]/g, '');
}

/**
 * Búsqueda mientras se escribe: pacientes cuyo nombre o documento contiene
 * el texto. Máximo 20, por nombre. Vacío si el texto es muy corto.
 */
export async function buscarPacientes(texto: string): Promise<Paciente[]> {
  const limpio = limpiarBusqueda(texto);
  if (limpio.length < 2) return [];

  const filtros = [`nombre.ilike.*${limpio}*`, `documento.ilike.*${limpio}*`];
  const norm = sinFormato(limpio);
  if (norm) filtros.push(`documento_norm.ilike.*${norm}*`);

  const { data, error } = await supabase
    .from('pacientes')
    .select(COLUMNAS)
    .or(filtros.join(','))
    .order('nombre')
    .limit(20);
  if (error) throw error;
  return (data ?? []).map(leer);
}

export async function obtenerPaciente(id: string): Promise<Paciente | null> {
  const { data, error } = await supabase.from('pacientes').select(COLUMNAS).eq('id', id).maybeSingle();
  if (error) throw error;
  return data ? leer(data) : null;
}

/** El paciente que ya tiene ese documento, si existe. */
export async function buscarPorDocumento(tipo: TipoDocumento, documento: string): Promise<Paciente | null> {
  const norm = sinFormato(paraGuardar(tipo, documento));
  if (!norm) return null;
  const { data, error } = await supabase
    .from('pacientes')
    .select(COLUMNAS)
    .eq('documento_norm', norm)
    .limit(1);
  if (error) throw error;
  return data && data.length > 0 ? leer(data[0]) : null;
}

export type ResultadoCrear =
  | { estado: 'creado'; paciente: Paciente }
  | { estado: 'existente'; paciente: Paciente };

/**
 * Crea un paciente. Si ya hay uno con el mismo documento (índice único sobre
 * documento_norm), devuelve ese en lugar de crear un duplicado.
 */
export async function crearPaciente(nombre: string, tipo: TipoDocumento, documento: string): Promise<ResultadoCrear> {
  const existente = await buscarPorDocumento(tipo, documento);
  if (existente) return { estado: 'existente', paciente: existente };

  const guardado = paraGuardar(tipo, documento);
  const { data, error } = await supabase
    .from('pacientes')
    .insert({
      nombre: nombre.trim(),
      tipo_documento: tipo,
      documento: guardado === '' ? null : guardado,
    })
    .select(COLUMNAS)
    .single();

  if (error) {
    // Otra persona pudo crear el mismo paciente hace un momento
    if (error.code === '23505') {
      const otro = await buscarPorDocumento(tipo, documento);
      if (otro) return { estado: 'existente', paciente: otro };
    }
    throw error;
  }
  return { estado: 'creado', paciente: leer(data) };
}
