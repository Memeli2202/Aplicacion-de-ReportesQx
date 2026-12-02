import { supabase } from './supabase';
import { BUCKET_DOCUMENTOS } from '@/config';
import type { Motivo } from './nombreArchivo';

export type TipoDocumentoPaciente = 'imagen' | 'documento';

export interface ResumenDocumento {
  id: string;
  pacienteId: string;
  pacienteNombre: string;
  doctorId: string;
  /** '' si no se pudo leer (permisos) */
  doctorNombre: string;
  /** null en documentos subidos antes de la versión 0.3.0 */
  motivo: Motivo | null;
  tipo: TipoDocumentoPaciente;
  titulo: string;
  fechaEstudio: string | null; // 'YYYY-MM-DD'
  descripcion: string;
  subidoPor: string;
  creadoEn: string; // ISO
  paginas: number;
}

const COLUMNAS =
  'id, paciente_id, doctor_id, motivo, tipo, titulo, fecha_estudio, descripcion, subido_por, created_at, ' +
  'pacientes(nombre), doctor:doctor_id(nombre), documento_archivos(count)';

function leer(fila: Record<string, any>): ResumenDocumento {
  return {
    id: fila.id,
    pacienteId: fila.paciente_id,
    pacienteNombre: fila.pacientes?.nombre ?? '',
    doctorId: fila.doctor_id,
    doctorNombre: fila.doctor?.nombre ?? '',
    motivo: fila.motivo === 'consulta' || fila.motivo === 'histeroscopia' ? fila.motivo : null,
    tipo: fila.tipo,
    titulo: fila.titulo,
    fechaEstudio: fila.fecha_estudio,
    descripcion: fila.descripcion ?? '',
    subidoPor: fila.subido_por,
    creadoEn: fila.created_at,
    paginas: fila.documento_archivos?.[0]?.count ?? 0,
  };
}

/** Documentos del paciente que este usuario puede ver (RLS decide cuáles). */
export async function documentosDelPaciente(pacienteId: string): Promise<ResumenDocumento[]> {
  const { data, error } = await supabase
    .from('documentos_paciente')
    .select(COLUMNAS)
    .eq('paciente_id', pacienteId)
    .order('created_at', { ascending: false });
  if (error) throw error;
  return (data ?? []).map(leer);
}

/** Un documento, o null si no existe o este usuario no puede verlo. */
export async function obtenerDocumento(id: string): Promise<ResumenDocumento | null> {
  const { data, error } = await supabase.from('documentos_paciente').select(COLUMNAS).eq('id', id).maybeSingle();
  if (error) throw error;
  return data ? leer(data) : null;
}

export interface ArchivoDocumento {
  orden: number;
  ruta: string; // storage_path
  tipoMime: string; // image/jpeg, image/png o application/pdf
}

/** Las páginas o archivos de un documento, en orden. */
export async function archivosDelDocumento(documentoId: string): Promise<ArchivoDocumento[]> {
  const { data, error } = await supabase
    .from('documento_archivos')
    .select('orden, storage_path, tipo_mime')
    .eq('documento_id', documentoId)
    .order('orden');
  if (error) throw error;
  return (data ?? []).map((f) => ({
    orden: f.orden as number,
    ruta: f.storage_path as string,
    tipoMime: f.tipo_mime as string,
  }));
}

/** Lo que este usuario subió desde las 00:00 de hoy (hora del teléfono). */
export async function subidosHoy(userId: string): Promise<ResumenDocumento[]> {
  const inicio = new Date();
  inicio.setHours(0, 0, 0, 0);
  const { data, error } = await supabase
    .from('documentos_paciente')
    .select(COLUMNAS)
    .eq('subido_por', userId)
    .gte('created_at', inicio.toISOString())
    .order('created_at', { ascending: false });
  if (error) throw error;
  return (data ?? []).map(leer);
}

/** ¿Quien lo subió todavía puede borrarlo? (24 horas, igual que las políticas) */
/**
 * Borra un documento: primero la fila (así deja de verse en todos lados y
 * se sabe si hay permiso) y después sus archivos de Storage, igual que el
 * escritorio.
 */
export async function borrarDocumento(id: string): Promise<void> {
  const { data: archivos, error: errorLista } = await supabase
    .from('documento_archivos')
    .select('storage_path')
    .eq('documento_id', id);
  if (errorLista) throw errorLista;
  const rutas = (archivos ?? []).map((a) => a.storage_path as string);

  const { error, count } = await supabase
    .from('documentos_paciente')
    .delete({ count: 'exact' })
    .eq('id', id);
  if (error) throw error;
  if (count === 0) {
    throw new Error('No tiene permiso para borrar este documento, o ya fue borrado.');
  }

  if (rutas.length > 0) {
    // Si falla, el documento ya no existe; solo quedarían archivos sueltos
    // (la consulta de huérfanos de add_secretarias.sql los encuentra).
    const { error: errorArchivos } = await supabase.storage.from(BUCKET_DOCUMENTOS).remove(rutas);
    if (errorArchivos) console.warn('No se pudieron borrar los archivos', errorArchivos);
  }
}

/** URL temporal (10 minutos) para ver una página. */
export async function urlTemporal(ruta: string): Promise<string> {
  const { data, error } = await supabase.storage.from(BUCKET_DOCUMENTOS).createSignedUrl(ruta, 600);
  if (error) throw error;
  return data.signedUrl;
}
