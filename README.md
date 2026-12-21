# Katya Mini Android

Aplicación Android nativa para la mascota interactiva Katya Mini.

## Estado

**Versión 0.1.0 — primera base nativa.**

Incluye:
- Proyecto Kotlin + Jetpack Compose.
- Personaje dibujado nativamente (sin depender de una página web).
- Animación suave de reposo.
- Reacciones locales: saludar, bailar y dormir.
- Sin permisos sensibles ni claves API.
- Sin modificar Katya AI Mobile ni Cory Companion.

## Compilar

El flujo de GitHub Actions compila un APK de depuración en cada push a `main`.

1. Abrí **Actions**.
2. Entrá en la ejecución más reciente de **Android APK**.
3. Esperá a que finalice **Build debug APK**.
4. Descargá el artefacto `katya-mini-android-debug`.

Este APK es para pruebas. Todavía no es una versión de publicación.

## Próximas etapas

1. Probar el personaje en un Android real y ajustar su diseño.
2. Integrar el arte del prototipo Katya Mini.
3. Crear el modo mascota flotante con permiso explícito de Android.
4. Añadir voz y conexión al cerebro remoto mediante una capa segura.
5. Incorporar notificaciones, pantalla y acciones locales con permisos granulares y confirmaciones.

No se incluyen todavía control global del teléfono, escucha en segundo plano ni lectura de notificaciones.
No guardar claves API ni secretos en este repositorio.
