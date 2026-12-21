# Katya Mini Android

Aplicación Android nativa para la mascota interactiva Katya Mini.

## Estado actual

**Versión 0.4.0 — chibi integrada, voz local, servicio flotante y anuncios de notificaciones por app.**

Incluye:
- Aplicación Android nativa con Kotlin y Jetpack Compose.
- Prototipo original katya-mini-0.2.html empaquetado como recurso local.
- Chibi Canvas con caminar, sentarse, dormir, saltar, trepar, bailar, hablar, arrastre, lanzamiento, partículas y efectos sonoros.
- Voz local Android TTS, con botón para silenciar y preferencia es-PY con alternativa es-ES.
- Servicio flotante Android separado, con ventana overlay, asa para arrastrar, movimiento ocasional y notificación persistente con acción Detener.
- Acceso opcional a notificaciones de Android mediante el servicio oficial NotificationListenerService.
- Anuncia el nombre de la aplicación que envió la notificación y provoca una reacción animada cuando Katya está flotando.
- No lee, almacena ni pronuncia el contenido privado de las notificaciones, mensajes, códigos ni vistas previas.
- JavaScript bridge limitado a contenido local; solicitudes externas bloqueadas y acceso a archivos/contenido deshabilitado.
- Sin claves API ni secretos en el APK.

## Activación de permisos

1. Para que Katya flote, tocá **Activar mascota flotante** y habilitá **Mostrar sobre otras apps** cuando Android lo solicite. Volvé a la app y tocá Activar otra vez.
2. Para los avisos, tocá **Activar avisos** y habilitá Katya Mini en **Acceso a notificaciones**.
3. Podés detener la mascota desde el botón Detener o desde la notificación persistente.

El acceso a notificaciones es opcional y revocable desde Ajustes de Android. Katya solo anuncia el nombre de la app para reducir la exposición accidental de información privada.

## Límites actuales

- El servicio flotante y el lector de notificaciones ya compilan, pero necesitan validación en un teléfono Android real.
- La notificación persistente de Katya indica que la mascota está activa; no es un mensaje recibido de otra aplicación.
- La voz es TTS del dispositivo, no una conversación conectada a Katya Brain.
- Los avisos se anuncian por nombre de aplicación, no por contenido del mensaje.
- La reacción al teclado sigue siendo una simulación dentro de la demo, no detección del teclado global.
- No hay captura de pantalla, accesibilidad, control global del teléfono ni conexión autenticada al Brain.

## Compilar

GitHub Actions genera un APK de depuración en cada push a main.

1. Abrí Actions.
2. Entrá en la ejecución más reciente de Android APK.
3. Esperá a que Build debug APK finalice correctamente.
4. Descargá el artefacto katya-mini-android-debug.

Este APK es para pruebas, no una versión firmada para publicación.

## Próximas etapas

1. Validar en Android real la mascota flotante, permisos, arrastre, voz, anuncios, animación y detención.
2. Añadir identidad criptográfica del dispositivo y conexión autenticada con Katya Brain.
3. Implementar protocolo local de acciones con lista permitida y confirmación en el teléfono.
4. Añadir entrada de voz y comprensión de pantalla con permisos explícitos e indicadores visibles.

No guardar claves API ni secretos en este repositorio.
