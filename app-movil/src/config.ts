/**
 * Datos del proyecto de Supabase (los mismos que usa la app de escritorio).
 *
 * La clave "publishable" está hecha para ir dentro de la app: lo que protege
 * los datos son las políticas RLS. NUNCA ponga aquí la clave secreta
 * (service_role).
 */
export const SUPABASE_URL = 'https://hekiisuiehxoinqqieum.supabase.co';
export const SUPABASE_PUBLISHABLE_KEY = 'sb_publishable_cPrGduWF7C8Et4WOyCsJRA_4Cy2AtYt';

/** Bucket privado creado por add_secretarias.sql */
export const BUCKET_DOCUMENTOS = 'documentos-pacientes';

/** Lado más largo de una foto o página al subirla, en píxeles. */
export const LADO_MAXIMO_IMAGEN = 2400;

/** Calidad JPEG al subir (0 a 1). */
export const CALIDAD_JPEG = 0.8;

/** Minutos en segundo plano antes de pedir de nuevo huella / Face ID. */
export const MINUTOS_BLOQUEO = 5;

/** Máximo de páginas por documento (el mismo límite que registrar_documento). */
export const MAX_PAGINAS = 50;
