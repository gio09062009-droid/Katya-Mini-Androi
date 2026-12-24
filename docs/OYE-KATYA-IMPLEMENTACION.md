# Oye Katya — implementación técnica

## Estado inicial auditado (2026-12-24)

- Rama base: `katya-mini-0.16-fixes`.
- Rama de trabajo: `katya-mini-wake-word`.
- `RECORD_AUDIO` ya está declarado.
- `FloatingKatyaService` mantiene la mascota flotante y usa reconocimiento de voz bajo demanda; no implementa detección continua de palabra clave.
- `KatyaVoiceCaptureActivity` abre la interfaz de reconocimiento del sistema; no sirve como detector permanente.
- No hay un servicio foreground dedicado de tipo `microphone`, ni control persistente de escucha activada/desactivada.

## Requisitos funcionales

1. El usuario activa y desactiva explícitamente «Oye Katya».
2. Desactivado significa que el detector se detiene y libera el micrófono.
3. Activado significa detección local, sin enviar audio continuo a un servidor.
4. El detector debe funcionar con la app fuera de pantalla y pantalla bloqueada cuando Android/OEM lo permitan.
5. Un servicio foreground de micrófono debe mostrar una notificación persistente y respetar permisos y restricciones de Android 14/15.
6. Al detectar la frase, iniciar una sesión de voz visible/indicada y no dejar el micrófono abierto por accidente.
7. Guardar el estado elegido por el usuario y restaurarlo solo cuando las reglas de Android permitan iniciar el servicio.

## Evaluación de motores

- **openWakeWord Android**: existe un port Kotlin con inferencia ONNX local y modelos preentrenados para «Hey Jarvis», «Alexa» y «Hey Mycroft». Admite modelos personalizados. El código openWakeWord es Apache 2.0, pero sus modelos preentrenados tienen licencia CC BY-NC-SA 4.0; no se deben empaquetar sin revisar esa licencia. El propio proyecto indica que actualmente solo soporta inglés de forma oficial. Su notebook de Colab permite entrenar prototipos rápidamente, pero recomienda miles de ejemplos positivos y abundantes negativos; el rendimiento para «Oye Katya» en español no está garantizado.
- **sherpa-onnx KWS**: documenta keyword spotting de vocabulario abierto y tiene aplicación Android de ejemplo, pero la documentación/comunidad indica que los modelos KWS preentrenados disponibles se centran en inglés/chino; para KWS español hay que entrenar/adaptar un modelo. sherpa-onnx sí tiene ASR español, pero usar ASR continuo para detectar una frase sería otra arquitectura y puede consumir más recursos.
- **Porcupine**: Android y palabras personalizadas, pero requiere AccessKey y un modelo de idioma apropiado. No se selecciona por ahora para evitar atar el proyecto a una credencial/condiciones externas.

## Decisión provisional

No implementar un bucle de micrófono falso ni usar Android SpeechRecognizer como escucha permanente. Los modelos KWS listos para usar que encontramos no resuelven directamente la frase española «Oye Katya». Hay dos rutas reales: entrenar un modelo KWS personalizado (openWakeWord/sherpa-onnx, con datos y validación) o probar ASR streaming español local y disparar solo cuando la transcripción coincida con la frase. Antes de integrar el servicio, medir tamaño, memoria, CPU y falsos positivos en un dispositivo comparable al Galaxy A05. Luego integrar el motor elegido en un servicio foreground de micrófono con interruptor persistente.

## Restricciones Android 14/15

- Declarar `FOREGROUND_SERVICE_MICROPHONE` y `android:foregroundServiceType="microphone"` en el servicio dedicado.
- Iniciar el servicio mientras una Activity está visible y el permiso `RECORD_AUDIO` está concedido; Android 14+ aplica restricciones de permisos while-in-use y no permite iniciar libremente este servicio desde background.
- No intentar reiniciar automáticamente el servicio de micrófono desde `BOOT_COMPLETED` en Android 15.
- Mantener notificación persistente y acción de detener escucha.

## Pruebas de aceptación en Galaxy A05 / Android 15

- Activar escucha desde la app y ver el indicador/notificación de micrófono.
- Decir «Oye Katya» varias veces, a distintas distancias y con ruido moderado.
- Comprobar falsos positivos con frases parecidas.
- Bloquear pantalla y esperar; verificar detección sin abrir la app.
- Quitar la app de recientes; verificar el comportamiento real del servicio.
- Desactivar escucha y comprobar que el servicio se detiene y el micrófono deja de estar ocupado.
- Revisar consumo de batería/temperatura durante una prueba prolongada.
- Repetir tras reinicio; no reactivar silenciosamente si el sistema no permite el inicio legítimo del servicio.

## Límites conocidos

No se puede garantizar que Samsung/Android mantenga el micrófono activo indefinidamente en segundo plano. La app debe mostrar claramente cuándo escucha y ofrecer un apagado inmediato. No se capturará ni transmitirá audio de llamadas telefónicas.
