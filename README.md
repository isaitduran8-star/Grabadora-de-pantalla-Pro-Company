# Grabadora de pantalla Pro Company

Grabador de pantalla accesible para Android, desarrollado por
Aplicaciones Company (Isait, `isaitduran8-star`), optimizado para
lectores de pantalla como Jieshuo y TalkBack.

Paquete: `com.company.grabadorapantalla.pro` · Android 10+ (API 29)

## Funciones

- Grabación con sin audio, micrófono, audio interno o ambos, con
  volúmenes independientes en modo combinado.
- Calidad/resolución, FPS y calidad AAC seleccionables; orientación
  automática, vertical u horizontal.
- Cuenta regresiva, duración máxima, pausa/reanudación y
  cronómetro en la notificación.
- Acciones en la notificación para activar/apagar el micrófono.
- Controles flotantes accesibles durante la grabación (micrófono,
  pausar/reanudar, detener, ocultar).
- Actividad puente para iniciar desde un plugin de Jieshuo con el
  consentimiento oficial de MediaProjection.
- Gestor de grabaciones: ordenar, renombrar, compartir, eliminar y
  carpeta de destino elegible (SAF).
- Tema oscuro y diálogos accesibles.
- **Actualizaciones automáticas** desde este repositorio: la app
  consulta `update.json`, avisa si hay una versión nueva y descarga
  el APK de Releases para instalarlo con confirmación del usuario.

## Actualizaciones

La app consulta
`https://raw.githubusercontent.com/isaitduran8-star/Grabadora-de-pantalla-Pro-Company/main/update.json`
al abrir (si está activado en Configuración) o manualmente con el
botón «Buscar actualizaciones». Para publicar una versión:

1. Sube `versionCode` y `versionName` en `app/build.gradle`.
2. Actualiza `update.json` con la nueva versión y la URL del APK.
3. Crea una etiqueta `vX.Y`; el flujo «Publicar» compila el APK de
   release firmado y crea la Release en GitHub.

El APK de actualización debe ir firmado con la misma clave que el
instalado. La clave **nunca** se sube al repositorio: el flujo de
publicación la lee de los secretos de GitHub
(`KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`,
`KEY_PASSWORD`).

## Compilación

Java nativo, sin dependencias externas. Con Gradle:

```bash
gradle assembleDebug
```
