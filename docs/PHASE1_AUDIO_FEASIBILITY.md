# Fase 1 — Viabilidad de audio y llamadas

Estado: investigación documental inicial; todavía falta una prueba física controlada en el Galaxy A05.

## Resumen ejecutivo

**No hay una ruta Android pública y fiable que permita a una app normal contestar una llamada celular y leer directamente el audio de ambos participantes en segundo plano.** Ser la app telefónica predeterminada permite gestionar la interfaz y el estado de la llamada, pero no concede el permiso privilegiado de captura del audio telefónico.

Por eso no se debe implementar auto-respuesta con conversación IA para llamadas SIM como si ya estuviera resuelto el audio.

## Evidencia de Android

1. **InCallService / ROLE_DIALER:** para sustituir la interfaz telefónica, la app debe solicitar el rol de teléfono predeterminado, manejar ACTION_DIAL y ofrecer interfaces completas de llamada entrante y en curso. Esto supone una responsabilidad grande y no resuelve por sí mismo el acceso al audio.
2. **Captura de audio durante una llamada:** la documentación de Android explica que la llamada conserva el audio; un servicio de accesibilidad puede capturar entrada bajo las condiciones descritas por la plataforma, pero capturar el audio telefónico TX/RX requiere que la app sea privilegiada/preinstalada y tenga CAPTURE_AUDIO_OUTPUT. Ese permiso no está disponible para apps normales de terceros.
3. **Core-Telecom:** es una vía para construir llamadas VoIP propias e integrarlas con Android Telecom; no convierte una llamada celular existente ni una llamada de WhatsApp en una sesión de audio accesible para Katya.

## Evaluación de rutas

| Ruta | Qué resuelve | Limitación | Decisión |
|---|---|---|---|
| InCallService + ROLE_DIALER | Detectar, mostrar y controlar llamadas compatibles con Android Telecom | No da acceso directo al audio de ambos lados | No avanzar a autoatención IA todavía |
| Accesibilidad + micrófono | Puede ayudar con interacción de UI y ciertos escenarios de entrada cuando el servicio está en primer plano | No garantiza audio remoto limpio, ejecución desatendida ni voz de salida bidireccional estable | Solo investigar en un prototipo aislado; no usar como promesa de producto |
| Altavoz + micrófono del teléfono | Conceptualmente podría probarse como puente acústico en una llamada atendida | Eco, cancelación de ruido, volumen, rutas de audio y privacidad hacen que sea frágil; no está validado en el A05 | No usar para producción ni auto-respuesta |
| VoIP propio con Core-Telecom | Katya podría conversar en llamadas iniciadas dentro de una solución VoIP propia | No responde automáticamente las llamadas SIM/WhatsApp existentes; requiere un servicio y conectividad propios | Posible proyecto separado, no reemplazo directo |
| Plataforma externa de telefonía | Puede conectar una llamada reenviada a un agente de voz en la nube | Requiere proveedor, número/reenrutamiento, conexión y normalmente costes; no es una solución local gratis | No contratar ni crear cuentas; fuera del alcance actual |
| Automatización de WhatsApp por accesibilidad o cliente no oficial | Puede aparentar tocar botones de la app | No ofrece una API pública de llamadas para terceros; es frágil y puede poner en riesgo la cuenta y privacidad | Descartada |

## WhatsApp

La documentación pública de ayuda describe cómo una persona responde llamadas desde la aplicación oficial, pero no documenta una API general para que una app externa conteste y procese esas llamadas. WhatsApp también advierte que las aplicaciones no oficiales pueden comprometer privacidad y seguridad y causar restricciones de cuenta. No implementar clientes modificados ni automatización que prometa acceso al audio de WhatsApp.

## Estado del proyecto Katya Mini

Inspección de la rama de trabajo:
- `applicationId`: `com.gio.katyamini`.
- `minSdk`: 26.
- `targetSdk`: 35.
- El manifest actual ya declara RECORD_AUDIO y contiene un servicio de accesibilidad para funciones existentes; no se debe reutilizar ni ampliar ese servicio para llamadas sin una evaluación separada de alcance, aviso, consentimiento y seguridad.
- El diagnóstico local usa el permiso de micrófono ya declarado; no necesita permisos de llamadas ni acceso a contactos.

## Prototipo local preparado en la rama

Se añadió `CallAudioLabActivity.kt` y un acceso **Diagnóstico de audio** en Katya Mini. Permite grabar hasta 60 segundos del micrófono, detener manualmente, guardar automáticamente un archivo WAV en el directorio privado de la app y reproducirlo. La grabación no se transmite ni se comparte. Al borrar los datos o desinstalar Katya Mini, el archivo privado se elimina. Esta prueba sirve para comprobar el micrófono y el altavoz normales del A05, pero **no prueba el audio de una llamada**. El código está en el PR borrador #4 y todavía requiere compilación/instalación y prueba física en el dispositivo.

## Decisión al cerrar la Fase 1

- **SIM:** no implementar todavía auto-respuesta conversacional. La vía nativa pública no ofrece el audio bidireccional requerido a una app normal.
- **WhatsApp:** no prometer integración de llamadas; solo considerar mecanismos oficiales si aparece una API pública adecuada.
- **Gratis:** no se ha confirmado una solución de producción gratuita para atender llamadas SIM/WhatsApp existentes con conversación IA.
- **Siguiente paso seguro:** prototipo técnico separado y manual, sin llamadas reales ni auto-respuesta: validar micrófono y altavoz del dispositivo con voz de prueba local. La grabación se conserva solo en el almacenamiento privado de la app para que el usuario pueda escucharla; no se transmite. Solo si la prueba ofrece resultados repetibles se evaluará un ensayo consentido con participantes conocidos.

## Fuentes oficiales consultadas

- Android Developers — InCallService: https://developer.android.com/reference/android/telecom/InCallService
- Android Developers — Sharing audio input: https://developer.android.com/media/platform/sharing-audio-input
- Android Developers — Telecom framework: https://developer.android.com/develop/connectivity/telecom
- Android Developers — Core-Telecom: https://developer.android.com/develop/connectivity/telecom/voip-app/telecom
- Android Manifest permissions — CAPTURE_AUDIO_OUTPUT: https://developer.android.com/reference/android/Manifest.permission#CAPTURE_AUDIO_OUTPUT
- WhatsApp Help Center — About unofficial WhatsApp apps: https://faq.whatsapp.com/1217634902127718
