# Doctor Helper móvil

App para que las secretarias (y los doctores) fotografíen o escaneen estudios
y resultados de los pacientes y los suban a Supabase. Los doctores los ven en
la app de escritorio.

Hecha con Expo (SDK 58), React Native y TypeScript.

## Antes de usarla

1. En Supabase, ejecute `add_secretarias.sql` (paso 8, después de
   `marca_por_doctor.sql`).
2. Cree la cuenta de la secretaria: Authentication > Users > Add user. Luego,
   en el editor SQL, póngale el rol y asígnele sus doctores (ejemplo (b) al
   final del script).

## Probarla en un teléfono

La app usa el escáner de documentos y la cámara, que no funcionan en "Expo Go".
Se usa una *development build* (una app de prueba propia), que se instala una
sola vez:

```bash
npm install
npx eas-cli@latest login                 # cuenta gratuita de expo.dev
npx eas-cli@latest build --profile development --platform android
#   -> al terminar da un enlace/QR para instalar el APK en el teléfono
npx eas-cli@latest device:create         # solo iPhone: registra el teléfono
npx eas-cli@latest build --profile development --platform ios
npm start                                 # abre el servidor; escanee el QR con la app instalada
```

Con la app de prueba instalada, cada cambio en el código aparece en el
teléfono al guardar, sin volver a construir.

## Publicarla para las secretarias

- **Android**: Google Play, pista de *prueba interna* (hasta 100 personas por
  correo, se actualiza como cualquier app). Requiere cuenta de Google Play
  Console (US$25 una vez).
- **iPhone**: TestFlight primero; luego, app "no listada" en el App Store.

Una vez configuradas las credenciales (`npx eas-cli@latest credentials` y un
primer `npx eas-cli@latest submit`), crear una etiqueta `v0.1.0` en GitHub
construye y envía ambas versiones (`.github/workflows/publicar.yml`; necesita
el secreto `EXPO_TOKEN`).

Antes de publicar, cambie `bundleIdentifier` / `package` en `app.json`
(ahora `com.doctorhelper.movil`) por el identificador definitivo.

## Comandos

```bash
npm run typecheck   # revisa los tipos
npm test            # pruebas de cédula/pasaporte, fechas y el PDF
```

## Cómo está organizada

```
src/config.ts               URL y clave publicable de Supabase, límites
src/app/                    pantallas (Expo Router: cada archivo es una pantalla)
  login.tsx                 inicio de sesión (no hay registro)
  (app)/index.tsx           buscar paciente
  (app)/nuevo-paciente.tsx  crear paciente
  (app)/paciente/[id].tsx   ficha y documentos del paciente
  (app)/agregar/[pacienteId].tsx  escanear / foto / PDF y subir
  (app)/subidos.tsx         subidos hoy y pendientes
  (app)/exportar/[pacienteId].tsx  elegir documentos y crear/compartir un PDF
src/lib/
  supabase.ts               cliente de Supabase
  almacenSeguro.ts          sesión guardada en el llavero del teléfono
  sesion.tsx                sesión, perfil, rol y doctores asignados
  documento.ts              reglas de cédula y pasaporte (igual que Documento.java)
  pacientes.ts, documentos.ts, perfil.ts   consultas
  cola.ts                   cola de subidas (nada se pierde sin internet)
  imagenes.ts               reduce fotos a 2400 px JPEG
  exportar.ts               baja los archivos y abre el menú de compartir
  pdfExpediente.ts          arma el PDF del expediente (se prueba sin teléfono)
  nombreArchivo.ts          motivo (consulta/histeroscopia) y nombre motivo_doctor_paciente_fecha
src/componentes/            botón, cámara, bloqueo con huella, filas, estilos
pruebas/                    pruebas que corren sin teléfono
```

## Privacidad

- Las fotos se toman dentro de la app y nunca van a la galería.
- Lo pendiente se guarda solo en la carpeta privada de la app y se borra al
  subirse (o al cerrar sesión).
- Al exportar, el PDF se arma en la caché privada de la app y sale solo por
  el menú de compartir. Se borra al exportar otra vez o al cerrar sesión.
- La sesión vive en el llavero (Keychain / Keystore). La app pide huella,
  Face ID o PIN al abrirse y después de 5 minutos en segundo plano.
- Android no permite capturas de pantalla; en iOS la vista previa del
  selector de apps sale borrosa.
- Solo va la clave publicable; las políticas RLS protegen los datos.
