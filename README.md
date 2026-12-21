# Katya Mini Android

Aplicación Android nativa para la mascota interactiva Katya Mini.

## Estado actual

**Versión 0.5.0 — chibi, voz, servicio flotante, avisos y vinculación criptográfica del dispositivo.**

Incluye:
- Aplicación Android nativa con Kotlin y Jetpack Compose.
- Prototipo original katya-mini-0.2.html empaquetado como recurso local.
- Chibi Canvas con caminar, sentarse, dormir, saltar, trepar, bailar, hablar, arrastre, lanzamiento, partículas y efectos sonoros.
- Voz local Android TTS, con botón para silenciar y preferencia es-PY con alternativa es-ES.
- Entrada de voz bajo demanda desde el botón Hablar; solicita permiso de micrófono solo al usarlo y envía la transcripción al chat autenticado.
- Control local y offline del volumen multimedia y brillo con comandos explícitos para subir, bajar o fijar un porcentaje.
- El brillo solicita acceso especial a Modificar ajustes del sistema solo cuando se intenta usar; no desactiva el brillo automático.
- Servicio flotante Android separado, con ventana overlay, asa para arrastrar, movimiento ocasional y notificación persistente con acción Detener.
- Acceso opcional a notificaciones de Android mediante el servicio oficial NotificationListenerService.
- Anuncia el nombre de la aplicación que envió la notificación y provoca una reacción animada cuando Katya está flotando.
- No lee, almacena ni pronuncia el contenido privado de las notificaciones, mensajes, códigos ni vistas previas.
- JavaScript bridge limitado a contenido local; solicitudes externas bloqueadas y acceso a archivos/contenido deshabilitado.
- Vinculación voluntaria con Katya Brain mediante desafío de un solo uso y firma ECDSA P-256 con clave privada no exportable de Android Keystore.\n- Vinculación con Katya Brain mediante desafío de un solo uso y firma ECDSA P-256 usando una clave privada no exportable de Android Keystore.\n- Chat móvil dedicado en /mobile/chat: exige y verifica una prueba de dispositivo de un solo uso en cada turno.\n- Contexto de conversación limitado a 18 mensajes en memoria durante la sesión; no se guarda en disco.\n- Sin claves API ni secretos en el APK.

## Activación de permisos

1. Para que Katya flote, tocá **Activar mascota flotante** y habilitá **Mostrar sobre otras apps** cuando Android lo solicite. Volvé a la app y tocá Activar otra vez.
2. Para los avisos, tocá **Activar avisos** y habilitá Katya Mini en **Acceso a notificaciones**.
3. Podés detener la mascota desde el botón Detener o desde la notificación persistente.

El acceso a notificaciones es opcional y revocable desde Ajustes de Android. Katya solo anuncia el nombre de la app para reducir la exposición accidental de información privada.

## Límites actuales

- El servicio flotante y el lector de notificaciones ya compilan, pero necesitan validación en un teléfono Android real.
- La notificación persistente de Katya indica que la mascota está activa; no es un mensaje recibido de otra aplicación.
- La voz de salida es TTS del dispositivo; la entrada usa el reconocedor de voz del sistema. No hay escucha permanente ni palabra de activación en segundo plano.
- Los avisos se anuncian por nombre de aplicación, no por contenido del mensaje.
- La reacción al teclado sigue siendo una simulación dentro de la demo, no detección del teclado global.
- La vinculación criptográfica identifica este teléfono ante el servicio de Skills; el chat general todavía no exige esa identidad y no debe considerarse autenticado.\n- Los controles locales se limitan al volumen multimedia y al brillo; no hay captura de pantalla, accesibilidad ni control global del teléfono.

## Compilar

GitHub Actions genera un APK de depuración en cada push a main.

1. Abrí Actions.
2. Entrá en la ejecución más reciente de Android APK.
3. Esperá a que Build debug APK finalice correctamente.
4. Descargá el artefacto katya-mini-android-debug.

Este APK es para pruebas, no una versión firmada para publicación.

## Próximas etapas

1. Validar en Android real la mascota flotante, permisos, arrastre, voz, anuncios, animación y detención.
2. Validar el emparejamiento y el chat seguro en un teléfono Android real.
3. Implementar protocolo local de acciones con lista permitida y confirmación en el teléfono.
4. Añadir entrada de voz y comprensión de pantalla con permisos explícitos e indicadores visibles.

No guardar claves API ni secretos en este repositorio.


## Mascota a pantalla completa

El servicio flotante usa una capa visual transparente de pantalla completa y una ventana táctil independiente que sigue el hitbox de Katya. La física del personaje usa el ancho y alto disponibles, escala de forma adaptable y aplica colisiones con los bordes laterales, techo y suelo. La capa visual no captura los toques del resto de la pantalla; solo la zona del personaje recibe gestos para tocar, arrastrar y lanzar.
