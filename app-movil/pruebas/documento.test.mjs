// Pruebas de las reglas de documento y fechas (sin teléfono):  npm test
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { paraGuardar, paraMostrar, paraMostrarSinTipo, sinFormato, validar, normalizarTipo } from '../src/lib/documento.ts';
import { aFechaIso, mascaraFecha, mostrarFecha } from '../src/lib/fecha.ts';

test('cédula: se guarda sin guiones y se muestra 000-0000000-0', () => {
  assert.equal(paraGuardar('cedula', '001-1234567-8'), '00112345678');
  assert.equal(paraMostrar('cedula', '00112345678'), '001-1234567-8');
  assert.equal(paraGuardar('cedula', '001123456789999'), '00112345678');
});

test('cédula: los guiones aparecen mientras se escribe (igual que el escritorio)', () => {
  assert.equal(paraMostrar('cedula', '001'), '001');
  assert.equal(paraMostrar('cedula', '0011'), '001-1');
  assert.equal(paraMostrar('cedula', '0011234567'), '001-1234567');
  assert.equal(paraMostrar('cedula', '00112345678'), '001-1234567-8');
});

test('pasaporte: letras y números en mayúscula, máximo 20', () => {
  assert.equal(paraGuardar('pasaporte', 'ps-12 34a'), 'PS1234A');
  assert.equal(paraGuardar('pasaporte', 'A'.repeat(30)).length, 20);
});

test('validar y normalizar', () => {
  assert.equal(validar('cedula', '001-123'), 'La cédula debe tener 11 dígitos');
  assert.equal(validar('cedula', ''), null);
  assert.equal(validar('cedula', '001-1234567-8'), null);
  assert.equal(validar('pasaporte', 'X1'), null);
  assert.equal(normalizarTipo(null), 'cedula');
  assert.equal(sinFormato('001-1234567-8'), '00112345678');
  assert.equal(paraMostrarSinTipo('00112345678'), '001-1234567-8');
  assert.equal(paraMostrarSinTipo('PS123'), 'PS123');
});

test('fechas dd/mm/aaaa', () => {
  const hoy = new Date(2026, 10, 26);
  assert.equal(mascaraFecha('25112026'), '25/11/2026');
  assert.equal(mascaraFecha('251'), '25/1');
  assert.equal(aFechaIso('', hoy), null);
  assert.equal(aFechaIso('25/11/2026', hoy), '2026-11-25');
  assert.equal(aFechaIso('26/11/2026', hoy), '2026-11-26');
  assert.throws(() => aFechaIso('31/02/2026', hoy), /no existe/);
  assert.throws(() => aFechaIso('27/11/2026', hoy), /futura/);
  assert.throws(() => aFechaIso('2/11/2026', hoy), /completa/);
  assert.equal(mostrarFecha('2026-11-25'), '25/11/2026');
});
