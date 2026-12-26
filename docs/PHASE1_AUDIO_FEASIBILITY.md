# Fase 1 — Viabilidad de audio y llamadas

Estado: investigación documental y pruebas locales completadas parcialmente. En el Galaxy A05, el medidor detecta sonido fuera de una llamada. Durante una prueba de llamada de WhatsApp con altavoz, el medidor marcó 0.00% / -120.0 dBFS y Android no expuso una configuración activa para la sesión de Katya. **Todavía no hay una prueba SIM documentada y verificada.**

## Resumen ejecutivo

**No hay una ruta Android pública y fiable que permita a una app normal capturar directamente el audio telefónico digital de ambos participantes en una llamada celular.** Ser la app telefónica predeterminada permite gestionar la interfaz y el estado de la llamada, pero no concede el permiso privilegiado de captura del audio telefónico.

Por eso no se debe implementar auto-respuesta con conversación IA para llamadas SIM como si el acceso bidireccional al audio ya estuviera resuelto.

## Evidencia de Android

1. **InCallService / ROLE_DIALER:** para sustituir la interfaz telefónica, la app debe solicitar el rol de teléfono predeterminado, manejar ACTION_DIAL y ofrecer interfaces completas de llamada entrante y en curso. Esto supone una responsabilidad grande y no resuelve por sí mismo el acceso al audio.
2. **Captura durante una llamada:** Android distingue entre la entrada del micrófono y el audio digital de la llamada. Su documentación contempla excepciones de captura de entrada para servicios de accesibilidad en condiciones concretas. Esa excepción no debe interpretarse como permiso general para leer el canal remoto (downlink/RX), ni como acceso a las fuentes VOICE_CALL, VOICE_UPLINK o VOICE_DOWNLINK. Para capturar directamente esos canales, Android exige una app privilegiada/preinstalada y CAPTURE_AUDIO_OUTPUT, permiso no disponible para una app normal de terceros.
3. **Salida de voz:** que Katya pueda reproducir audio por el altavoz del teléfono no significa que Android lo enrute al canal de llamada. No existe una garantía pública para inyectar TTS en una llamada celular desde una app ordinaria.
4. **Core-Telecom:** es una vía para construir llamadas VoIP propias e integrarlas con Android Telecom; no convierte una llamada celular existente ni una llamada de WhatsApp en una sesión de audio accesible para Katya.

## Evaluación de rutas

| Ruta | Qué resuelve | Limitación | Decisión |
|---|---|---|---|
| InCallService + ROLE_DIALER | Detectar, mostrar y controlar llamadas compatibles con Android Telecom | No concede acceso al audio digital de ambos lados ni inyección de voz | No avanzar a autoatención IA todavía |
| Accesibilidad + micrófono | Android contempla captura de entrada por servicios de accesibilidad en condiciones concretas | No equivale a leer el audio remoto digital ni garantiza ejecución desatendida o salida de voz en la llamada | No asumir viabilidad; investigar solo en prototipo separado y consentido |
| Altavoz + micrófono (puente acústico) | En teoría, el micrófono podría captar acústicamente la voz remota reproducida por el altavoz durante una llamada en altavoz | Eco, cancelación de ruido, volumen, enrutamiento y privacidad; tampoco resuelve por sí solo cómo inyectar la voz de Katya a la llamada | No validado en el A05; no usar en producción |
| VoIP propio con Core-Telecom | Katya podría conversar en llamadas iniciadas dentro de una solución VoIP propia | No responde automáticamente las llamadas SIM/WhatsApp existentes; requiere servicio y conectividad propios | Posible proyecto separado, no reemplazo directo |
| Plataforma externa de telefonía | Puede conectar una llamada reenviada a un agente de voz en la nube | Requiere proveedor, número/reenrutamiento, conexión y normalmente costes; no es una solución local gratis | No contratar ni crear cuentas; fuera del alcance actual |
| Automatización de WhatsApp por accesibilidad o cliente no oficial | Puede aparentar tocar botones de la app | No ofrece una API pública general de llamadas para terceros; es frágil y puede poner en riesgo la cuenta y privacidad | Descartada |

## WhatsApp

La documentación pública no ofrece una API general para que una app externa conteste y procese llamadas de WhatsApp. No implementar clientes modificados ni automatización que prometa acceso al audio de WhatsApp.

## Estado del proyecto Katya Mini

Inspección de la rama de trabajo:
- `applicationId`: `com.gio.katyamini`.
- `minSdk`: 26.
- `targetSdk`: 35.
- El manifest declara RECORD_AUDIO y contiene un servicio de accesibilidad para funciones existentes; no se debe reutilizar ni ampliar ese servicio para llamadas sin una evaluación separada de alcance, aviso, consentimiento y seguridad.
- El diagnóstico local usa el permiso de micrófono ya declarado; no necesita permisos de llamadas ni acceso a contactos.
- El usuario probó la grabación local de hasta 60 segundos y confirmó que la grabación y reproducción se oyen correctamente. Esto valida micrófono/altavoz normales, no audio de llamadas.

## Prototipo local

`CallAudioLabActivity.kt` permite grabar hasta 60 segundos del micrófono, detener manualmente, guardar un WAV en el directorio privado de la app, reproducirlo por bloques y detener la reproducción. La pantalla impide iniciar otra reproducción mientras una ya está activa y ofrece eliminar manualmente el archivo guardado con confirmación. Al cerrar la actividad se solicitan la detención y liberación de los recursos de captura y reproducción. Esta grabación solo ocurre después de tocar el botón de grabación; no es automática ni captura llamadas. El archivo no se transmite ni se comparte. **No captura llamadas.**

## Diagnóstico de captura informado por Android

El medidor de 20 segundos muestra el nivel recibido por la sesión `AudioRecord` de Katya (el porcentaje es una escala respecto al máximo digital, no un porcentaje de salud o sensibilidad del micrófono) y, en Android 10 / API 29 o superior, la configuración que Android informa para esa misma sesión:
- `isClientSilenced()`: indica si el framework silencia el audio entregado a esta app por la política de captura concurrente.
- `getAudioSource()`: muestra la fuente activa de la ruta de captura.
- `getAudioDevice()`: muestra el tipo y nombre del dispositivo de entrada cuando Android lo informa.
- `registerAudioRecordingCallback()` observa cambios de configuración; se registra antes de iniciar la captura y se desregistra al finalizar.
- También se muestra el modo de `AudioManager` y la cantidad de configuraciones de captura activas que el framework expone a la app.

**Interpretación importante:** estos datos describen únicamente la sesión de captura de Katya y la información que Android decide exponer. No detectan de forma fiable una llamada, no dan acceso al audio remoto y no habilitan audio bidireccional. Si Android no expone una configuración para la sesión de Katya, no se puede leer `isClientSilenced()`; la ausencia de configuración no demuestra por sí sola que el framework la haya silenciado.

En versiones anteriores a Android 10, el diagnóstico detallado se indica como no disponible y el medidor de nivel sigue funcionando. La medición en vivo no guarda ni transmite muestras.

## Prueba de llamada de WhatsApp en el Galaxy A05

Prueba realizada por el usuario durante una llamada de **WhatsApp**, con el altavoz encendido:
- Fuera de la llamada, el medidor de Katya detecta sonido.
- Durante la llamada, el medidor marcó 0.00% / -120.0 dBFS.
- La pantalla indicó que Android todavía no había informado una configuración activa para la sesión de Katya.
- La consulta inicial de `activeRecordingConfiguration` tampoco devolvió una configuración para esa sesión en ese momento.

**Interpretación prudente:** el resultado confirma que esta implementación de `AudioRecord` no recibió señal útil durante esa prueba de WhatsApp en el A05. La ausencia de configuración no demuestra por sí sola que `isClientSilenced()` sea verdadero ni identifica con certeza la causa interna. Tampoco demuestra que todas las rutas acústicas o todos los dispositivos Android se comporten igual.

**Prueba SIM:** pendiente. No atribuir a una llamada celular los resultados de la prueba de WhatsApp.

## Decisión y siguiente paso

- **SIM:** no implementar todavía auto-respuesta conversacional. La vía nativa pública no ofrece el audio bidireccional requerido a una app normal. La prueba específica en este Galaxy A05 sigue pendiente.
- **WhatsApp:** no prometer integración de llamadas; solo reconsiderarla si aparece una API oficial adecuada.
- **Gratis:** no se ha confirmado una solución de producción gratuita para atender llamadas SIM/WhatsApp existentes con conversación IA.
- **Siguiente investigación:** estudiar si un prototipo manual de puente acústico con altavoz puede captar de forma inteligible la voz remota en el A05. Debe ser una prueba voluntaria, con la otra persona informada y sin grabar ni almacenar la conversación. Aun si la escucha acústica funciona, queda por resolver cómo enviar la voz de Katya al canal telefónico. No habilitar auto-respuesta ni permisos/roles telefónicos para esta etapa.

## Fuentes oficiales consultadas

- Android Developers — InCallService: https://developer.android.com/reference/android/telecom/InCallService
- Android Developers — Sharing audio input: https://developer.android.com/media/platform/sharing-audio-input
- Android Developers — Telecom framework: https://developer.android.com/develop/connectivity/telecom
- Android Developers — Core-Telecom: https://developer.android.com/develop/connectivity/telecom/voip-app/telecom
- Android Manifest permissions — CAPTURE_AUDIO_OUTPUT: https://developer.android.com/reference/android/Manifest.permission#CAPTURE_AUDIO_OUTPUT


## Prototipo 2 — micrófono desde Accesibilidad durante llamada

Se añadió a la rama de pruebas un experimento manual y temporal para el Galaxy A05:
- La captura se inicia únicamente cuando el usuario pulsa «Probar micrófono durante llamada (20 s)».
- La captura se ejecuta desde el servicio de Accesibilidad existente, usando `VOICE_RECOGNITION` a 48 kHz, no desde la actividad normal.
- Solo calcula el nivel RMS/dBFS y muestra el estado de captura que Android informa.
- No conserva muestras, no genera WAV, no transcribe, no transmite audio y no reproduce voz.
- Requiere el servicio de Accesibilidad de Katya Mini activado, permiso de micrófono y una llamada activa en modo `IN_CALL` o `IN_COMMUNICATION`.
- El usuario debe avisar a la otra persona y activar el altavoz. Se debe probar primero una llamada SIM y luego WhatsApp, por separado.
- La prueba se detiene manualmente o al completar 20 segundos; al cerrar el diagnóstico se solicita detenerla.

**Estado:** código añadido a la rama; compilación y prueba física de esta nueva función todavía pendientes. Que Android permita captura concurrente por Accesibilidad no garantiza que el A05 entregue a Katya la voz remota reproducida por el altavoz. Si el nivel sube cuando habla la otra persona mientras el usuario permanece en silencio, será evidencia de puente acústico de entrada, no acceso digital al audio de llamada. Aunque funcione, todavía no resuelve cómo enviar la voz de Katya a la otra persona.
