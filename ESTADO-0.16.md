# Katya Mini 0.16.0 — estado de la rama de correcciones

Rama: `katya-mini-0.16-fixes`
Base: `main` (0.15.0)

## Cambios aplicados en esta rama

- Se añadió `KatyaDialer.kt`: llamadas salientes con confirmación explícita, cancelación, expiración de 60 segundos, selección numerada de contactos duplicados y rechazo de caracteres de códigos especiales.
- Se añadieron validaciones antes de iniciar llamadas. Los números reconocidos como emergencia se derivan al marcador del sistema para revisión y confirmación manual.
- Se añadió `KatyaCalls.kt` para contestar o finalizar llamadas bajo petición del usuario. No captura, graba ni transmite audio.
- El contestado automático permanece deshabilitado. No se activó porque la detección segura de llamadas en espera no está verificada en el Galaxy A05.
- Se añadió `KatyaPermissionActivity.kt`. Solicita los permisos requeridos; después de concederlos, el usuario debe repetir la orden. La reanudación automática de la orden original todavía no está implementada.
- `DeviceCommandRouter.kt` conserva la URL original, incluidas mayúsculas/minúsculas de ruta y consulta; admite HTTP/HTTPS y evita transformar la URL a minúsculas.
- Se agregó apertura de aplicaciones instaladas cuando el nombre visible del launcher coincide exactamente.
- Se declaró el conjunto de permisos telefónicos y contactos, y la actividad de permisos.
- Se actualizó la versión a 0.16.0.

## Estado funcional

| Módulo | Estado |
|---|---|
| Llamadas salientes | Implementado con confirmación; pendiente de prueba real |
| Contactos duplicados | Selección numerada implementada; pendiente de prueba |
| Contestación manual | Implementada; pendiente de validar permisos y dispositivo |
| Cortar llamada | Implementado; pendiente de validar |
| Contestación automática | Deshabilitada por seguridad hasta verificar llamada en espera y añadir indicador visible |
| Voz dentro de llamadas | No implementada; la app no accede al audio de llamada |
| Grabación/transcripción de llamadas | No implementada |
| Permisos | Solicitud implementada; se debe repetir la orden después de concederlos |
| URLs | Conservación de mayúsculas implementada; pendiente de prueba de navegación |
| Abrir apps instaladas | Coincidencia exacta del nombre del launcher; pendiente de prueba |

## Verificación pendiente

- Compilación Gradle completa en GitHub Actions.
- Pruebas automatizadas para caducidad, contactos duplicados, validación telefónica y preservación de URLs.
- Prueba en Samsung Galaxy A05 con Android 15.
- Regresión de mascota flotante, chat, voz, volumen, brillo, accesibilidad y notificaciones.

**No considerar esta rama lista para instalar hasta que la compilación CI termine correctamente y se completen las pruebas en dispositivo.**
