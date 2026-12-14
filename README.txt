Grabadora de pantalla Pro Company — versión 3.1 (experimental)

Paquete: com.company.grabadorapantalla.pro
Min Android: 10 / API 29. Target API 35.
La versión 3.0 agrega una actividad puente transparente para iniciar la grabación desde un plugin de Jieshuo y presentar el consentimiento oficial de MediaProjection de Android, sin mostrar una pantalla propia de la grabadora.
La APK 3.1 está compilada y firmada; todavía falta probarla en dispositivo real.

Funciones añadidas en 3.1:
- Selector de tema oscuro; los cambios se aplican en la pantalla principal, el gestor y Acerca de.
- Controles flotantes para micrófono, pausar/reanudar, detener y ocultar, con nombres y etiquetas accesibles.
- La superposición requiere activar manualmente el permiso especial de Android en Ajustes; se muestra solo mientras la grabación está activa y se quita al detener.

Funciones añadidas en 3.0:
- Actividad transparente exportada para recibir la acción com.company.grabadorapantalla.pro.PLUGIN_RECORD.
- Después del consentimiento de captura, inicia RecordingService con los ajustes guardados en la app; el usuario aún confirma la captura en el diálogo de Android.
- Plugin PPK de prueba en jieshuo-plugin/main.lua; usa service.startActivity para abrir la actividad puente explícita.
- No se omite el consentimiento ni se reutiliza un permiso de captura.

Funciones añadidas en 2.9:
- MediaCodec puede devolver temporalmente que no hay búfer de entrada disponible. Ahora la grabadora espera hasta 2 segundos y drena salidas de audio y video antes de reportar un bloqueo real, en lugar de detenerse tras dos intentos.
- Si el codificador permanece bloqueado por 2 segundos, el mensaje de error ahora lo identifica como posible bloqueo del códec del dispositivo.

Las funciones 3.0 de actividad puente para Jieshuo se conservan en la base y no se han validado en dispositivo real.

Funciones añadidas en 2.8:
- Cuando se inició con audio interno, activar micrófono desde la notificación cambia a micrófono como fuente única y suspende audio interno para evitar duplicación; al apagar micrófono vuelve a audio interno.

Funciones añadidas en 2.6:
- Se corrige la discontinuidad de audio usando lectura bloqueante por fuente, colas concurrentes y marcas de tiempo continuas; código no probado aún en teléfono.

Funciones añadidas en 2.5:
- Acciones en la notificación para activar/apagar micrófono durante captura de audio.
- Captura interna solicita el permiso RECORD_AUDIO, como requiere Android.
- Si el permiso de micrófono no estaba concedido al activar desde notificación, se solicita al usuario y la grabación de audio interno continúa mientras decide.

Funciones añadidas en 2.4:
- Acerca de como pantalla independiente, abierta desde Configuración.
- Todos los enlaces de YouTube, WhatsApp y Telegram están en Acerca de.
- Paquete personalizado: com.company.grabadorapantalla.pro.

Funciones añadidas en 2.3:
- El crédito de Acerca de dice “Desarrollado por aplicaciones Company”.
- Enlaces accesibles en Acerca de: canal de YouTube, grupo de WhatsApp, canal y grupo de Telegram.

Funciones añadidas en 2.1:
- Interruptor Mostrar diálogo al salir; Atrás confirma o cierra directamente.
- Interruptor Mostrar el diálogo inicial; bienvenida en cada inicio mientras esté activado.
- Bienvenida incluye el texto proporcionado y botón de contacto con Aplicaciones Company por WhatsApp.
- Botón de WhatsApp también en Configuración.

Funciones añadidas en 2.0:
- Cuenta regresiva de 0, 3, 5 o 10 segundos después de autorizar la captura.
- Duración máxima de 10, 30, 60 o 120 minutos; detener y guardar automáticamente.
- Calidad/resolución, FPS y calidad AAC seleccionables.
- Orientación automática, vertical u horizontal (dimensionado de salida).
- Volúmenes independientes de micrófono y audio interno en modo combinado.
- Opción de mantener la pantalla encendida durante la grabación.
- Aviso si quedan menos de 200 MB libres.
- Selector SAF para elegir carpeta de destino.
- Notificación con cronómetro de grabación.
- La interfaz anuncia inicio, pausa y detención y muestra tiempo transcurrido.
- Gestor: ordenar por fecha, nombre, duración y tamaño; muestra duración, resolución y tamaño; renombrar; selección múltiple para compartir/eliminar.
- El gestor lee Movies/Grabaciones o la carpeta SAF seleccionada.

Contacto WhatsApp: https://wa.me/message/56AAVK4YDMJFL1

Mostrar toques:
Android no deja a una aplicación normal cambiar automáticamente la opción global de desarrollador. El botón de ayuda abre la configuración de desarrollador y explica que hay que activar "Mostrar toques" manualmente.

La APK está firmada con la misma clave de prueba usada en las versiones 1.x en este espacio de trabajo. Aun así, todas las funciones nuevas necesitan prueba en el teléfono real; no afirmes que funcionan hasta confirmación del usuario.
