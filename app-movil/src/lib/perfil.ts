import { supabase } from './supabase';

export type Rol = 'secretaria' | 'doctor' | 'admin';

export interface Perfil {
  id: string;
  nombre: string;
  rol: Rol;
}

export interface Doctor {
  id: string;
  nombre: string;
}

const ROLES_PERMITIDOS: readonly string[] = ['secretaria', 'doctor', 'admin'];

/** Lee el perfil del usuario con sesión. Devuelve null si el rol no puede usar la app. */
export async function obtenerPerfil(userId: string): Promise<Perfil | null> {
  const { data, error } = await supabase
    .from('perfiles')
    .select('id, nombre, rol')
    .eq('id', userId)
    .maybeSingle();
  if (error) throw error;
  if (!data || !ROLES_PERMITIDOS.includes(data.rol)) return null;
  return { id: data.id, nombre: data.nombre ?? '', rol: data.rol as Rol };
}

/**
 * Doctores para los que este usuario puede subir documentos:
 *  - secretaria: los asignados en secretaria_doctor (pueden ser varios)
 *  - doctor: él mismo
 *  - admin: todos los doctores
 */
export async function misDoctores(perfil: Perfil): Promise<Doctor[]> {
  if (perfil.rol === 'doctor') {
    return [{ id: perfil.id, nombre: perfil.nombre }];
  }

  let ids: string[] | null = null;
  if (perfil.rol === 'secretaria') {
    const { data, error } = await supabase
      .from('secretaria_doctor')
      .select('doctor_id')
      .eq('secretaria_id', perfil.id);
    if (error) throw error;
    ids = (data ?? []).map((f) => f.doctor_id as string);
    if (ids.length === 0) return [];
  }

  let consulta = supabase.from('perfiles').select('id, nombre').order('nombre');
  consulta = ids ? consulta.in('id', ids) : consulta.eq('rol', 'doctor');
  const { data, error } = await consulta;
  if (error) throw error;
  return (data ?? []).map((f) => ({ id: f.id as string, nombre: (f.nombre as string) ?? '' }));
}
