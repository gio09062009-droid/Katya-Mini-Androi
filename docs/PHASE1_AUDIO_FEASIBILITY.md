# Fase 1 — Viabilidad de audio y llamadas

Estado: investigación documental y pruebas locales completadas. En el Galaxy A05, el medidor detecta sonido fuera de una llamada, pero durante una llamada SIM con altavoz marca 0.00% / -120 dBFS.

## Resumen ejecutivo

**No hay una ruta Android pública y fiable que permita a una app normal capturar directamente el audio telefónico digital de ambos participantes en una llamada celular.** Ser la app telefónica predeterminada permite gestionar la interfaz y el estado de la llamada, pero no concede el permiso privilegiado de captura del audio telefónico.

Por eso no se debe implementar auto-respuesta con conversación IA para llamadas SIM como si el acceso bidireccional al audio ya estuviera resuelto.

## Evidencia de Android

1. **InCallService / ROLE_DIALER:** para sustituir la interfaz telefónica, la app debe solicitar el rol de teléfono predeterminado, manejar ACTION_DIAL y ofrecer interfaces completas de llamada entrante y en curso. Esto supone una responsabilidad grande y no resuelve por sí mismo el acceso al audio.
2. **Captura durante una llamada:** Android distingue entre la entrada del micrófono y el audio digital de la llamada. Su documentación dice que, durante una llamada, una app ordinaria normalmente no recibe el micrófono; contempla excepciones para servicios de accesibilidad en condiciones concretas. Esa excepción no debe interpretarse como permiso general para leer el canal remoto (downlink/RX), ni como acceso a las fuentes VOICE_CALL, VOICE_UPLINK o VOICE_DOWNLINK. Para capturar directamente esos canales, Android exige una app privilegiada/preinstalada y CAPTURE_AUDIO_OUTPUT, permiso no disponible para una app normal de terceros.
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

`CallAudioLabActivity.kt` permite grabar hasta 60 segundos del micrófono, detener manualmente, guardar automáticamente un WAV en el directorio privado de la app y reproducirlo. La grabación no se transmite ni se comparte. Al borrar los datos o desinstalar Katya Mini, el archivo privado se elimina. La prueba local ya fue validada por el usuario. **No captura llamadas.**

## Segunda prueba: estado de captura informado por Android

Se amplió el medidor de 20 segundos para registrar, solo en pantalla y sin guardar muestras, el estado que el framework informa sobre la sesión `AudioRecord` de Katya (Android 10 / API 29 o superior):
- `isClientSilenced()`: indica si el framework está silenciando el audio entregado a esta app por la política de captura concurrente.
- `getAudioSource()`: muestra la fuente activa de la ruta de captura.
- `getAudioDevice()`: muestra el tipo y nombre del dispositivo de entrada cuando Android lo informa.
- `registerAudioRecordingCallback()` permite observar cambios de configuración; se registra antes de iniciar la captura y se desregistra al finalizar.

**Interpretación importante:** `isClientSilenced()` no detecta llamadas y no explica por sí solo por qué se silenció la captura. La documentación lo relaciona con la política de captura concurrente (por ejemplo, cuando la app deja de tener un proceso o servicio en primer plano). Un valor `false` tampoco demuestra que el micrófono esté recibiendo la voz remota de una llamada. El dato solo describe la captura que Android entrega a la sesión de Katya; no proporciona audio remoto ni habilita audio bidireccional.

En versiones anteriores a Android 10, el diagnóstico detallado se indica como no disponible y el medidor de nivel sigue funcionando como antes. No se agregaron permisos ni se guardan/transmiten muestras en la medición en vivo.

## Tercera prueba: llamada SIM en el Galaxy A05

Prueba realizada por el usuario con una llamada SIM activa y el altavoz encendido:
- Fuera de la llamada, el medidor de Katya sí detecta sonido.
- Durante la llamada, el medidor queda en 0.00% / -120.0 dBFS.
- La pantalla muestra: “Android todavía no informó una configuración activa. Esperando cambios…”.
- No se observó una configuración activa de captura para la sesión de Katya en esa prueba.

**Revisión del código:** el medidor registra el callback antes de iniciar AudioRecord y, después de startRecording(), consulta también activeRecordingConfiguration. Por tanto, el mensaje observado no significa simplemente que faltó esperar un callback: la consulta inicial tampoco devolvió una configuración para esa sesión en ese momento.

**Interpretación prudente:** el resultado confirma que esta implementación de AudioRecord no recibe señal útil durante esa llamada en el A05. La ausencia de configuración no demuestra por sí sola que isClientSilenced() sea verdadero: ese valor solo puede leerse cuando Android entrega una configuración. Tampoco identifica con certeza la causa interna del silencio. El contraste con la prueba fuera de llamada apunta a una restricción de captura asociada al estado de llamada, pero no demuestra que toda ruta acústica o todo dispositivo Android se comporte igual.

No se cambió el código de captura ni se añadieron permisos. La siguiente etapa es evaluar por separado, de forma manual y consentida, si el micrófono puede captar acústicamente el sonido del altavoz; esto no daría acceso digital al canal remoto ni resolvería cómo transmitir la voz de Katya hacia la llamada.
## Decisión y siguiente paso

- **SIM:** no implementar todavía auto-respuesta conversacional. La vía nativa pública no ofrece el audio bidireccional requerido a una app normal.
- **WhatsApp:** no prometer integración de llamadas; solo reconsiderarla si aparece una API oficial adecuada.
- **Gratis:** no se ha confirmado una solución de producción gratuita para atender llamadas SIM/WhatsApp existentes con conversación IA.
- **Siguiente investigación:** estudiar si un prototipo manual de puente acústico con altavoz puede captar de forma inteligible la voz remota en el A05, sin grabar ni almacenar una llamada. Esta prueba, si se realiza, debe ser voluntaria, con otra persona informada y de confianza, y no se debe confundir con acceso directo al audio digital de la llamada. Aun si la escucha acústica funciona, queda por resolver por separado cómo enviar la voz de Katya al canal telefónico. No habilitar auto-respuesta ni permisos/roles telefónicos para esta etapa.

## Fuentes oficiales consultadas

- Android Developers — InCallService: https://developer.android.com/reference/android/telecom/InCallService
- Android Developers — Sharing audio input: https://developer.android.com/media/platform/sharing-audio-input
- Android Developers — Telecom framework: https://developer.android.com/develop/connectivity/telecom
- Android Developers — Core-Telecom: https://developer.android.com/develop/connectivity/telecom/voip-app/telecom
- Android Manifest permissions — CAPTURE_AUDIO_OUTPUT: https://developer.android.com/reference/android/Manifest.permission#CAPTURE_AUDIO_OUTPUT
