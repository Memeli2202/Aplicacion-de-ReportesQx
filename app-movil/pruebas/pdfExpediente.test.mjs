// Pruebas del PDF del expediente (sin teléfono):  npm test
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { PDFDocument } from 'pdf-lib';
import { armarPdf } from '../src/lib/pdfExpediente.ts';

// Imagen PNG de 1x1 y un PDF de 2 páginas hechos aquí mismo
const PNG = Uint8Array.from(Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAIAAACQd1PeAAAADElEQVR4nGP4z8AAAAMBAQDJ/pLvAAAAAElFTkSuQmCC', 'base64'));
async function pdfDePaginas(n) {
  const d = await PDFDocument.create();
  for (let i = 0; i < n; i++) d.addPage();
  return d.save();
}

const base = {
  paciente: 'María Peña Núñez',
  identificacion: 'Cédula: 001-1234567-8',
  generado: 'Generado el 30/11/2026 por Ana',
};

test('portada + una página por imagen + las páginas del PDF del laboratorio', async () => {
  const bytes = await armarPdf({
    ...base,
    documentos: [
      { titulo: 'Hemograma', detalles: ['Estudio del 12/11/2026'], descripcion: 'Ayunas', archivos: [
        { tipoMime: 'image/png', bytes: PNG }, { tipoMime: 'image/png', bytes: PNG }] },
      { titulo: 'Sonografía', detalles: [], descripcion: '', archivos: [
        { tipoMime: 'application/pdf', bytes: await pdfDePaginas(3) }] },
    ],
  });
  const pdf = await PDFDocument.load(bytes);
  // 1 portada + 2 imágenes (la 1ª bajo el título) + 1 título de la sonografía + 3 del PDF
  assert.equal(pdf.getPageCount(), 1 + 2 + 1 + 3);
});

test('un archivo que no bajó, un PDF dañado y emojis no rompen el PDF', async () => {
  const bytes = await armarPdf({
    ...base,
    paciente: 'Paciente 😀 con emoji',
    documentos: [{
      titulo: 'Resultados ✅', detalles: ['x'], descripcion: 'línea 1\nlínea 2\t' + 'palabra'.repeat(40),
      archivos: [
        { tipoMime: 'image/jpeg', bytes: null },
        { tipoMime: 'application/pdf', bytes: new TextEncoder().encode('%PDF-1.4 roto') },
        { tipoMime: 'image/jpeg', bytes: new Uint8Array([1, 2, 3]) },
      ],
    }],
  });
  const pdf = await PDFDocument.load(bytes);
  assert.ok(pdf.getPageCount() >= 2);
  assert.equal(pdf.getTitle(), 'Expediente de Paciente 😀 con emoji');
});

test('muchos documentos: el índice pasa a una segunda página', async () => {
  const documentos = Array.from({ length: 60 }, (_, i) => ({
    titulo: `Estudio ${i + 1}`, detalles: ['Estudio del 01/01/2026'], descripcion: '', archivos: [],
  }));
  const pdf = await PDFDocument.load(await armarPdf({ ...base, documentos }));
  assert.ok(pdf.getPageCount() >= 62);
});
