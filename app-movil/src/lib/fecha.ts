/** Fechas como en el escritorio: se escriben y se muestran dd/mm/aaaa. */

/** Pone las barras mientras se escribe: 2 -> 25 -> 25/1 -> 25/11/2026 */
export function mascaraFecha(texto: string): string {
  const d = texto.replace(/[^0-9]/g, '').slice(0, 8);
  if (d.length <= 2) return d;
  if (d.length <= 4) return `${d.slice(0, 2)}/${d.slice(2)}`;
  return `${d.slice(0, 2)}/${d.slice(2, 4)}/${d.slice(4)}`;
}

/**
 * 'dd/mm/aaaa' -> 'aaaa-mm-dd'. Vacío -> null.
 * Lanza un error con el mensaje para mostrar si la fecha no es válida o es futura.
 */
export function aFechaIso(texto: string, hoy: Date = new Date()): string | null {
  const t = texto.trim();
  if (t === '') return null;
  const m = /^(\d{2})\/(\d{2})\/(\d{4})$/.exec(t);
  if (!m) throw new Error('Escriba la fecha completa: dd/mm/aaaa');
  const dia = Number(m[1]);
  const mes = Number(m[2]);
  const anio = Number(m[3]);
  const fecha = new Date(anio, mes - 1, dia);
  if (fecha.getFullYear() !== anio || fecha.getMonth() !== mes - 1 || fecha.getDate() !== dia || anio < 1900) {
    throw new Error('La fecha no existe');
  }
  const finDeHoy = new Date(hoy.getFullYear(), hoy.getMonth(), hoy.getDate(), 23, 59, 59);
  if (fecha > finDeHoy) throw new Error('La fecha del estudio no puede ser futura');
  return `${m[3]}-${m[2]}-${m[1]}`;
}

/** 'aaaa-mm-dd' -> 'dd/mm/aaaa' */
export function mostrarFecha(iso: string | null | undefined): string {
  if (!iso) return '';
  const [a, m, d] = iso.slice(0, 10).split('-');
  return `${d}/${m}/${a}`;
}

/** Fecha y hora local de un timestamp: '26/11/2026 3:45 p. m.' */
export function mostrarFechaHora(iso: string): string {
  const f = new Date(iso);
  const dd = String(f.getDate()).padStart(2, '0');
  const mm = String(f.getMonth() + 1).padStart(2, '0');
  let h = f.getHours();
  const ampm = h >= 12 ? 'p. m.' : 'a. m.';
  h = h % 12 || 12;
  return `${dd}/${mm}/${f.getFullYear()} ${h}:${String(f.getMinutes()).padStart(2, '0')} ${ampm}`;
}
