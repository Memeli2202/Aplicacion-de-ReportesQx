import { randomUUID } from 'expo-crypto';
import { Directory, File, Paths } from 'expo-file-system';
import { supabase, mensajeDeError } from './supabase';
import { borrarSinError, prepararImagen } from './imagenes';
import type { TipoDocumentoPaciente } from './documentos';
import { nombreDocumento, paraStorage, type Motivo } from './nombreArchivo';
import { BUCKET_DOCUMENTOS } from '@/config';

/**
 * Cola de subidas.
 *
 * Al tocar "Subir", el documento se guarda primero en la carpeta privada de
 * la app (pendientes/{id}/) y después se sube. Si se va el internet o se
 * cierra la app, queda ahí y se reintenta más tarde. Nada pasa por la galería.
 *
 * Subir = 1) cada archivo a Storage, 2) registrar_documento() en la base.
 * Un documento solo aparece en el escritorio cuando el paso 2 termina, y
 * repetir cualquiera de los dos pasos es seguro.
 */

export interface ArchivoPendiente {
  /** 'consulta_Dra-Ana-Perez_Maria-Lopez_30-11-2026_1.jpg'… (antes de 0.3.0: '1.jpg') */
  nombre: string;
  tipoMime: 'image/jpeg' | 'application/pdf';
  bytes: number;
  subido: boolean;
}

export interface Pendiente {
  id: string; // también será el id del documento en la base
  pacienteId: string;
  pacienteNombre: string;
  doctorId: string;
  doctorNombre: string;
  tipo: TipoDocumentoPaciente;
  /** Falta en lo que quedó en la cola antes de la versión 0.3.0 */
  motivo?: Motivo | null;
  titulo: string;
  fechaEstudio: string | null; // 'YYYY-MM-DD'
  descripcion: string;
  archivos: ArchivoPendiente[];
  creadoEn: string;
  ultimoError: string | null;
}

export interface Borrador {
  pacienteId: string;
  pacienteNombre: string;
  doctorId: string;
  doctorNombre: string;
  tipo: TipoDocumentoPaciente;
  motivo: Motivo;
  titulo: string;
  fechaEstudio: string | null;
  descripcion: string;
  /** Fotos/páginas (JPEG ya preparado con prepararImagen) o un PDF. */
  paginas: { uri: string; tipoMime: 'image/jpeg' | 'application/pdf' }[];
}

const LIMITE_BYTES = 15 * 1024 * 1024; // igual que el bucket

function carpetaRaiz(): Directory {
  const raiz = new Directory(Paths.document, 'pendientes');
  if (!raiz.exists) raiz.create({ intermediates: true, idempotent: true });
  return raiz;
}

function carpetaDe(id: string): Directory {
  return new Directory(carpetaRaiz(), id);
}

function guardarMeta(p: Pendiente): void {
  const meta = new File(carpetaDe(p.id), 'meta.json');
  meta.write(JSON.stringify(p));
}

function rutaEnStorage(p: Pendiente, a: ArchivoPendiente): string {
  return `${p.doctorId}/${p.pacienteId}/${p.id}/${a.nombre}`;
}

/** Guarda el documento en la cola (copia los archivos a la carpeta privada). */
export function encolar(b: Borrador): Pendiente {
  if (b.paginas.length === 0) throw new Error('Agregue al menos una foto o página.');

  const id = randomUUID();
  const carpeta = carpetaDe(id);
  carpeta.create({ intermediates: true, idempotent: true });

  // motivo_doctor_paciente_fecha; con varias páginas se les agrega _1, _2…
  const base = paraStorage(
    nombreDocumento({ motivo: b.motivo, doctor: b.doctorNombre, paciente: b.pacienteNombre, fecha: b.fechaEstudio }),
  );
  const archivos: ArchivoPendiente[] = [];
  b.paginas.forEach((pagina, i) => {
    const extension = pagina.tipoMime === 'application/pdf' ? 'pdf' : 'jpg';
    const nombre = b.paginas.length === 1 ? `${base}.${extension}` : `${base}_${i + 1}.${extension}`;
    const origen = new File(pagina.uri);
    if (origen.size > LIMITE_BYTES) {
      carpeta.delete();
      throw new Error(`El archivo ${i + 1} pasa de 15 MB.`);
    }
    origen.copySync(new File(carpeta, nombre));
    archivos.push({ nombre, tipoMime: pagina.tipoMime, bytes: origen.size, subido: false });
  });

  const pendiente: Pendiente = {
    id,
    pacienteId: b.pacienteId,
    pacienteNombre: b.pacienteNombre,
    doctorId: b.doctorId,
    doctorNombre: b.doctorNombre,
    tipo: b.tipo,
    motivo: b.motivo,
    titulo: b.titulo.trim(),
    fechaEstudio: b.fechaEstudio,
    descripcion: b.descripcion.trim(),
    archivos,
    creadoEn: new Date().toISOString(),
    ultimoError: null,
  };
  guardarMeta(pendiente);

  // Los temporales (cámara, escáner, caché) ya no hacen falta
  b.paginas.forEach((pagina) => borrarSinError(pagina.uri));
  return pendiente;
}

/** Todo lo que falta por subir, del más viejo al más nuevo. */
export function listarPendientes(): Pendiente[] {
  const lista: Pendiente[] = [];
  for (const elemento of carpetaRaiz().list()) {
    if (!(elemento instanceof Directory)) continue;
    const meta = new File(elemento, 'meta.json');
    if (!meta.exists) {
      // carpeta a medio crear (la app se cerró copiando): no sirve
      elemento.delete();
      continue;
    }
    try {
      lista.push(JSON.parse(meta.textSync()) as Pendiente);
    } catch {
      elemento.delete();
    }
  }
  return lista.sort((a, b) => a.creadoEn.localeCompare(b.creadoEn));
}

function esDuplicado(error: unknown): boolean {
  const e = error as { statusCode?: string | number; message?: string };
  return String(e?.statusCode) === '409' || /already exists|duplicate/i.test(e?.message ?? '');
}

/** Intenta subir un pendiente. Devuelve true si quedó registrado. */
export async function subirPendiente(p: Pendiente): Promise<boolean> {
  const carpeta = carpetaDe(p.id);
  try {
    for (const archivo of p.archivos) {
      if (archivo.subido) continue;
      const contenido = await new File(carpeta, archivo.nombre).bytes();
      const { error } = await supabase.storage
        .from(BUCKET_DOCUMENTOS)
        .upload(rutaEnStorage(p, archivo), contenido, { contentType: archivo.tipoMime, upsert: false });
      // 409 = ya estaba subido de un intento anterior
      if (error && !esDuplicado(error)) throw error;
      archivo.subido = true;
      guardarMeta(p);
    }

    const { error } = await supabase.rpc('registrar_documento', {
      p_id: p.id,
      p_paciente_id: p.pacienteId,
      p_doctor_id: p.doctorId,
      p_tipo: p.tipo,
      p_motivo: p.motivo ?? null,
      p_titulo: p.titulo,
      p_fecha_estudio: p.fechaEstudio,
      p_descripcion: p.descripcion,
      p_archivos: p.archivos.map((a) => ({
        storage_path: rutaEnStorage(p, a),
        tipo_mime: a.tipoMime,
        bytes: a.bytes,
      })),
    });
    if (error) throw error;

    carpeta.delete();
    return true;
  } catch (error) {
    p.ultimoError = mensajeDeError(error, 'No se pudo subir');
    if (carpeta.exists) guardarMeta(p);
    return false;
  }
}

let procesando: Promise<number> | null = null;

/**
 * Sube todo lo pendiente, uno por uno. Si ya se está subiendo, espera a esa
 * misma vuelta en lugar de empezar otra. Devuelve cuántos quedan.
 */
export function subirTodo(): Promise<number> {
  if (!procesando) {
    procesando = (async () => {
      try {
        for (const p of listarPendientes()) {
          await subirPendiente(p);
        }
        return listarPendientes().length;
      } finally {
        procesando = null;
      }
    })();
  }
  return procesando;
}

/** Descarta un pendiente: borra la copia local y lo que ya se había subido. */
export async function descartarPendiente(p: Pendiente): Promise<void> {
  const subidos = p.archivos.filter((a) => a.subido).map((a) => rutaEnStorage(p, a));
  if (subidos.length > 0) {
    await supabase.storage.from(BUCKET_DOCUMENTOS).remove(subidos);
  }
  const carpeta = carpetaDe(p.id);
  if (carpeta.exists) carpeta.delete();
}

/** Borra la cola entera (al cerrar sesión, para no dejar datos en el teléfono). */
export function vaciarCola(): void {
  const raiz = new Directory(Paths.document, 'pendientes');
  if (raiz.exists) raiz.delete();
}

export { prepararImagen };
