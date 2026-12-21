# Katya Mini Android

Aplicación Android nativa para la mascota interactiva Katya Mini.

## Estado actual

**Versión 0.3.0 — chibi integrada, voz local y primer servicio flotante.**

Incluye:
- Aplicación Android nativa con Kotlin y Jetpack Compose.
- Prototipo original katya-mini-0.2.html empaquetado como recurso local.
- Chibi Canvas con caminar, sentarse, dormir, saltar, trepar, bailar, hablar, arrastre, lanzamiento, partículas y efectos sonoros.
- Voz local Android TTS, con botón para silenciar y preferencia es-PY con alternativa es-ES.
- Página local servida mediante AndroidX WebKit WebViewAssetLoader.
- Servicio flotante Android separado, con ventana overlay, asa para arrastrar, movimiento ocasional y notificación persistente con acción Detener.
- Servicio flotante iniciado solo desde el botón del usuario y tras conceder el permiso especial de superposición.
- JavaScript bridge limitado a contenido local; solicitudes externas bloqueadas y acceso a archivos/contenido deshabilitado.
- Sin claves API ni secretos en el APK.

## Límites actuales

- El servicio flotante y el WebView están implementados en código, pero necesitan validación en un teléfono Android real.
- Android exige que el usuario habilite manualmente el permiso "Mostrar sobre otras apps".
- La notificación persistente informa que la mascota está activa; todavía no es un lector de notificaciones de otras aplicaciones.
- La voz es TTS del dispositivo para frases del prototipo; todavía no es una conversación conectada a Katya Brain.
- La reacción al teclado es una simulación dentro de la demo, no detección del teclado global.
- No hay captura de pantalla, accesibilidad, control global del teléfono ni conexión autenticada al Brain.

## Permisos

El permiso de superposición se solicita únicamente al tocar "Activar mascota flotante". El servicio mantiene una notificación visible con acción para detenerlo. El usuario puede detenerlo desde la propia notificación o desde el botón Detener de la app.

## Compilar

GitHub Actions genera un APK de depuración en cada push a main.

1. Abrí Actions.
2. Entrá en la ejecución más reciente de Android APK.
3. Esperá a que Build debug APK finalice correctamente.
4. Descargá el artefacto katya-mini-android-debug.

Este APK es para pruebas, no una versión firmada para publicación.

## Próximas etapas

1. Validar el servicio flotante en Android real: permiso, movimiento, arrastre, TTS, detención y consumo de batería.
2. Corregir cualquier incompatibilidad encontrada en el Galaxy A05.
3. Añadir conexión autenticada a Katya Brain con identidad de dispositivo y protocolo de acciones estructurado.
4. Implementar el lector de notificaciones con exclusiones y privacidad de contenido.
5. Añadir voz de entrada y comprensión de pantalla mediante permisos explícitos y controles visibles.

No guardar claves API ni secretos en este repositorio.
