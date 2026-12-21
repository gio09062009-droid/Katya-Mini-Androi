# Katya Mini Android

Aplicación Android nativa para la mascota interactiva Katya Mini.

## Estado actual

**Versión 0.2.0 — prototipo visual integrado en APK.**

Incluye:
- Contenedor Android nativo con Kotlin y Jetpack Compose.
- Prototipo original katya-mini-0.2.html empaquetado dentro del APK.
- Chibi dibujada en Canvas, con estados idle, caminar, sentarse, dormir, saltar, trepar, bailar, hablar y reacción al teclado simulado dentro de la app.
- Arrastre y lanzamiento dentro del área de la aplicación, partículas y efectos de sonido del prototipo.
- Recurso local servido mediante AndroidX WebKit WebViewAssetLoader.
- JavaScript habilitado únicamente para el prototipo local; acceso a archivos y contenido deshabilitado; navegación externa bloqueada.
- Sin permisos sensibles ni claves API.
- Sin modificar Katya AI Mobile ni Cory Companion.

## Límites que siguen pendientes

- La mascota todavía vive dentro de la aplicación; aún no flota sobre otras apps.
- La reacción al teclado es la del campo de texto de esta demo, no la detección del teclado global de Android.
- El chat del prototipo es demostrativo; todavía no se conecta a Katya Brain.
- Los sonidos son efectos locales; aún no hay voz conversacional/TTS ni escucha.
- No hay lector de notificaciones, captura de pantalla ni control del dispositivo.

## Compilar

GitHub Actions genera un APK de depuración en cada push a main.

1. Abrí Actions.
2. Entrá en la ejecución más reciente de Android APK.
3. Esperá a que finalice Build debug APK.
4. Descargá el artefacto katya-mini-android-debug.

Este APK es para pruebas, no una versión firmada para publicación.

## Próximas etapas

1. Probar el prototipo integrado en un Android real y corregir cualquier fallo visual o de interacción.
2. Convertir el personaje a un componente Android mantenible o conservar el motor Canvas aislado según resultados de rendimiento.
3. Crear el servicio flotante Android con permiso explícito de superposición y límites de batería.
4. Añadir conexión autenticada con Katya Brain y protocolo de acciones estructurado.
5. Añadir voz, notificaciones y comprensión de pantalla con permisos granulares, indicadores visibles y confirmaciones.

No guardar claves API ni secretos en este repositorio.
