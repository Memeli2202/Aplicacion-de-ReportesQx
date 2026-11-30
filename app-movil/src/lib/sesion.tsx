import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react';
import type { Session } from '@supabase/supabase-js';
import { supabase, mensajeDeError } from './supabase';
import { misDoctores, obtenerPerfil, type Doctor, type Perfil } from './perfil';
import { vaciarCola } from './cola';
import { limpiarExportaciones } from './exportar';

interface EstadoSesion {
  cargando: boolean;
  sesion: Session | null;
  perfil: Perfil | null;
  doctores: Doctor[];
  /** Mensaje para la pantalla de inicio de sesión (p. ej. "esta cuenta no tiene acceso"). */
  aviso: string | null;
  /** true si inició sesión en esta apertura de la app (no hace falta pedir huella). */
  recienEntro: boolean;
  iniciarSesion: (correo: string, contrasena: string) => Promise<string | null>;
  cerrarSesion: () => Promise<void>;
  recargarDoctores: () => Promise<void>;
}

const Contexto = createContext<EstadoSesion | null>(null);

export function ProveedorSesion({ children }: { children: ReactNode }) {
  const [cargando, setCargando] = useState(true);
  const [sesion, setSesion] = useState<Session | null>(null);
  const [perfil, setPerfil] = useState<Perfil | null>(null);
  const [doctores, setDoctores] = useState<Doctor[]>([]);
  const [aviso, setAviso] = useState<string | null>(null);
  const [recienEntro, setRecienEntro] = useState(false);

  /** Lee perfil y doctores; si el rol no puede usar la app, cierra la sesión. */
  const cargarUsuario = useCallback(async (s: Session | null) => {
    if (!s) {
      setSesion(null);
      setPerfil(null);
      setDoctores([]);
      setCargando(false);
      return;
    }
    try {
      const p = await obtenerPerfil(s.user.id);
      if (!p) {
        setAviso('Esta cuenta no tiene acceso a la app móvil. Pida a la administradora que le asigne el rol de secretaria.');
        await supabase.auth.signOut();
        return;
      }
      setPerfil(p);
      setDoctores(await misDoctores(p));
      setSesion(s);
    } catch (error) {
      // Sin internet al abrir: se queda con la sesión guardada, pero sin perfil
      // no se puede trabajar; se muestra el error en el inicio de sesión.
      setAviso(mensajeDeError(error, 'No se pudo leer su perfil.'));
      setSesion(null);
    } finally {
      setCargando(false);
    }
  }, []);

  useEffect(() => {
    supabase.auth.getSession().then(({ data }) => cargarUsuario(data.session));
    const { data } = supabase.auth.onAuthStateChange((evento, s) => {
      // No llamar a Supabase dentro de este callback (recomendación de
      // supabase-js): se hace en el siguiente ciclo.
      if (evento === 'SIGNED_IN' || evento === 'SIGNED_OUT') {
        setTimeout(() => cargarUsuario(s), 0);
      } else if (evento === 'TOKEN_REFRESHED' && s) {
        setSesion(s);
      }
    });
    return () => data.subscription.unsubscribe();
  }, [cargarUsuario]);

  const iniciarSesion = useCallback(async (correo: string, contrasena: string) => {
    setAviso(null);
    const { error } = await supabase.auth.signInWithPassword({ email: correo.trim(), password: contrasena });
    if (error) return mensajeDeError(error);
    setRecienEntro(true);
    return null;
  }, []);

  const cerrarSesion = useCallback(async () => {
    vaciarCola();
    limpiarExportaciones();
    setRecienEntro(false);
    await supabase.auth.signOut();
  }, []);

  const recargarDoctores = useCallback(async () => {
    if (perfil) setDoctores(await misDoctores(perfil));
  }, [perfil]);

  const valor = useMemo(
    () => ({ cargando, sesion, perfil, doctores, aviso, recienEntro, iniciarSesion, cerrarSesion, recargarDoctores }),
    [cargando, sesion, perfil, doctores, aviso, recienEntro, iniciarSesion, cerrarSesion, recargarDoctores],
  );
  return <Contexto.Provider value={valor}>{children}</Contexto.Provider>;
}

export function useSesion(): EstadoSesion {
  const valor = useContext(Contexto);
  if (!valor) throw new Error('useSesion fuera de ProveedorSesion');
  return valor;
}
