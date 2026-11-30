import { supabase } from './supabase';
import { BUCKET_DOCUMENTOS } from '@/config';

export type TipoDocumentoPaciente = 'imagen' | 'documento';

export interface ResumenDocumento {
  id: string;
  pacienteId: string;
  pacienteNombre: string;
  doctorId: string;
  tipo: TipoDocumentoPaciente;
  titulo: string;
  fechaEstudio: string | null; // 'YYYY-MM-DD'
  descripcion: string;
  subidoPor: string;
  creadoEn: string; // ISO
  paginas: number;
}

const COLUMNAS =
  'id, paciente_id, doctor_id, tipo, titulo, fecha_estudio, descripcion, subido_por, created_at, ' +
  'pacientes(nombre), documento_archivos(count)';

function leer(fila: Record<string, any>): ResumenDocumento {
  return {
    id: fila.id,
    pacienteId: fila.paciente_id,
    pacienteNombre: fila.pacientes?.nombre ?? '',
    doctorId: fila.doctor_id,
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
export function sePuedeBorrar(doc: ResumenDocumento, userId: string): boolean {
  return doc.subidoPor === userId && Date.now() - new Date(doc.creadoEn).getTime() < 24 * 60 * 60 * 1000;
}

/** Borra un documento: primero sus archivos de Storage y luego la fila. */
export async function borrarDocumento(id: string): Promise<void> {
  const { data: archivos, error: errorLista } = await supabase
    .from('documento_archivos')
    .select('storage_path')
    .eq('documento_id', id);
  if (errorLista) throw errorLista;

  const rutas = (archivos ?? []).map((a) => a.storage_path as string);
  if (rutas.length > 0) {
    const { error } = await supabase.storage.from(BUCKET_DOCUMENTOS).remove(rutas);
    if (error) throw error;
  }

  const { error, count } = await supabase
    .from('documentos_paciente')
    .delete({ count: 'exact' })
    .eq('id', id);
  if (error) throw error;
  if (count === 0) {
    throw new Error('Ya no se puede borrar (pasaron más de 24 horas o no es suyo).');
  }
}

/** URL temporal (10 minutos) para ver una página. */
export async function urlTemporal(ruta: string): Promise<string> {
  const { data, error } = await supabase.storage.from(BUCKET_DOCUMENTOS).createSignedUrl(ruta, 600);
  if (error) throw error;
  return data.signedUrl;
}
