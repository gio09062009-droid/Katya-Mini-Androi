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
- **Porcupine (Picovoice)**: candidato principal para el primer prototipo. Su documentación oficial confirma Android, entrenamiento de frases personalizadas desde texto, español y procesamiento local. Requiere un AccessKey y un archivo `.pv` de idioma español además del `.ppn` de «Oye Katya». La clave se usa para validar el uso del SDK; no se debe subir al repositorio ni incluirla en texto plano en el APK. Antes de adoptarlo definitivamente hay que revisar los límites/licencia de la cuenta y el tratamiento de la clave. Fuentes: documentación oficial de Porcupine y su API de modelos.

## Decisión provisional

Usar Porcupine como primer candidato de integración, porque documenta expresamente palabras personalizadas y español. No incrustar credenciales ni archivos de modelo inexistentes. El siguiente paso de implementación es preparar una integración que lea AccessKey de forma segura y que pueda generar/instalar el modelo personalizado español de «Oye Katya»; la clave deberá introducirse en el propio dispositivo o configurarse como secreto de CI, nunca guardarse en Git. Si la cuenta/condiciones no sirven, volver a la alternativa open-source experimental.

No usar Android SpeechRecognizer como escucha permanente. Android advierte que puede transmitir audio a servidores remotos y que no está diseñado para reconocimiento continuo. Los modelos sherpa-onnx españoles que encontramos no son un detector KWS pequeño listo para usar; algunos ASR españoles tienen cientos de MB y no son adecuados como primera opción para el Galaxy A05.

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
