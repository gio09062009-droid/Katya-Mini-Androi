# Katya Mini — Asistente de llamadas

Estado: diseño técnico inicial. Esta rama no modifica `main` ni la rama de memoria compartida.

## Objetivo del producto

Katya puede atender llamadas entrantes cuando el usuario activa la función, identificarse claramente como una asistente de IA de Giovanni, conversar con la persona, resolver asuntos cotidianos dentro de límites configurables y tomar recados.

Debe distinguir entre:
- Información que puede comunicar sin consultar.
- Decisiones sencillas previamente autorizadas (por ejemplo, proponer que vuelvan a llamar más tarde).
- Compromisos, datos privados o decisiones importantes que requieren consultar a Giovanni.

Katya no debe afirmar que es Giovanni ni ocultar que es una IA. Si se habilita transcripción o grabación de llamadas, debe existir aviso y consentimiento adecuados; por defecto no se almacenará el contenido completo de llamadas.

### Si Katya no puede resolver una solicitud

Usará una política de respaldo en este orden: (1) intentará consultar a Giovanni por un canal disponible; (2) si no logra contactarlo, ofrecerá tomar un recado con los datos que la persona quiera dejar; (3) confirmará que el recado quedó registrado solo si el guardado fue exitoso y se despedirá educadamente. No inventará que contactó a Giovanni ni que guardó el recado. Si no existe un canal de consulta disponible, pasará directamente al recado. La atención automática tendrá un control visible para desactivarla inmediatamente.

### Cómo consulta a Giovanni

Katya usará ambos canales: (1) una notificación interactiva para que Giovanni pueda responder por texto y (2) un aviso de voz de Katya para llamar su atención. La notificación incluirá contexto mínimo y acciones claras para responder o indicar que no está disponible. Si Giovanni no responde dentro del tiempo configurado, Katya seguirá el procedimiento de recado; no dejará a la persona esperando indefinidamente. El canal de voz no debe reproducir en público información privada.

### Llamadas salientes por orden de Giovanni

Cuando Giovanni dé una instrucción como «Katya, llamá a papá y avisale que hoy no voy a ir a casa», el objetivo es que Katya pueda iniciar la llamada al contacto elegido, identificarse como asistente de IA y transmitir el mensaje autorizado. Si la persona hace preguntas, Katya podrá escucharlas, pedir aclaraciones y registrarlas para Giovanni, sin inventar respuestas ni asumir compromisos no autorizados. Al terminar, le enviará a Giovanni un resumen con las preguntas y respuestas relevantes mediante notificación y, si está habilitado, aviso de voz. Si la persona plantea una decisión importante o pide información que Katya no tiene autorizada, Katya dirá que debe consultarlo y trasladará la pregunta a Giovanni. El resultado de la llamada (atendida, no atendida, mensaje transmitido o pendiente) debe informarse con precisión.

## Hallazgos de plataforma

- Para gestionar llamadas celulares con la interfaz propia, Android requiere que la app solicite el rol de aplicación telefónica predeterminada y que implemente `InCallService`, además de las pantallas de llamada entrante y en curso.
- Ser la app telefónica predeterminada permite gestionar la llamada, pero no concede acceso general al audio digital de ambos participantes.
- Android contempla excepciones de captura de entrada para servicios de accesibilidad en determinadas condiciones durante una llamada. Esto no debe confundirse con acceso directo al canal remoto digital ni con permiso para capturar `VOICE_CALL`, `VOICE_UPLINK` o `VOICE_DOWNLINK`.
- Las fuentes digitales de audio de llamada requieren `CAPTURE_AUDIO_OUTPUT`, un permiso reservado a componentes privilegiados del sistema. Una app Android corriente no puede depender de él.
- Reproducir TTS por el altavoz del teléfono no garantiza que la voz se inyecte en el canal telefónico.
- WhatsApp mantiene su propia integración de llamadas. No se debe asumir que `InCallService` puede contestar o procesar llamadas de WhatsApp; la automatización mediante accesibilidad sería frágil y no resuelve por sí sola el acceso al audio remoto.

## Decisión técnica

No implementar un botón que conteste automáticamente y luego simule que Katya puede escuchar y hablar por la llamada si Android no ofrece esa ruta de audio. Antes de activar auto-respuesta real, debe validarse una arquitectura que permita audio bidireccional de forma legítima y fiable.

## Fases

1. **Viabilidad de audio:** investigación documental inicial completada en `docs/PHASE1_AUDIO_FEASIBILITY.md`. La documentación pública no ofrece a una app normal acceso fiable al audio digital de ambos lados de llamadas SIM; WhatsApp tampoco documenta una API general de llamadas para terceros. La investigación también distingue la captura de micrófono por accesibilidad del acceso al canal remoto digital.
2. **Prueba de audio local:** prototipo manual en `CallAudioLabActivity.kt`, accesible desde «Diagnóstico de audio». Graba hasta 60 segundos solo después de tocar el botón, permite detener antes, guarda un WAV en el almacenamiento privado, permite reproducirlo por bloques, detener la reproducción y eliminar manualmente el archivo. Evita iniciar reproducciones simultáneas y solicita detener/liberar los recursos de audio al cerrar la pantalla. El usuario ya confirmó que la grabación y reproducción se oyen correctamente en el Galaxy A05. El archivo no se transmite a Internet. Esta prueba valida micrófono y altavoz normales; no valida el audio de llamadas.
3. **Viabilidad de puente acústico:** prototipo manual añadido a la rama de pruebas. Usa el servicio de Accesibilidad existente con `VOICE_RECOGNITION` a 48 kHz para medir el nivel del micrófono durante una llamada activa, sin guardar, transcribir ni transmitir audio. Requiere Accesibilidad y permiso de micrófono, se activa manualmente durante 20 segundos y debe probarse con altavoz y consentimiento de la otra persona. Falta compilar y validar en el Galaxy A05, primero SIM y después WhatsApp. Aunque detecte acústicamente la voz remota, queda por resolver cómo enviar la voz de Katya al canal telefónico. No habilitar auto-respuesta ni pedir el rol de teléfono predeterminado para esta fase.
4. **Gestión SIM:** solo si una ruta bidireccional viable queda demostrada, evaluar solicitud opcional del rol de teléfono predeterminado, `InCallService`, notificaciones y UI de llamada; conservar la app telefónica actual del usuario si rechaza el rol.
5. **Conversación:** conectar STT, motor de diálogo y TTS con límites de autonomía, identificación de IA, control de privacidad y manejo de errores.
6. **WhatsApp:** investigar únicamente mecanismos oficialmente compatibles; no prometer control de llamadas de terceros.
7. **Pruebas:** llamadas de prueba consentidas, sin grabación por defecto; verificar respuesta, audio en ambos sentidos, salida segura y desactivación inmediata.

## Criterios de aceptación

- La función está desactivada por defecto y se puede activar/desactivar manualmente.
- Katya se identifica como IA al inicio de cada llamada.
- En llamadas entrantes, puede responder preguntas y tomar recados; las decisiones importantes se escalan a Giovanni.
- En llamadas salientes solicitadas por Giovanni, transmite el mensaje autorizado, recoge las preguntas de la otra persona y se las comunica a Giovanni mediante notificación y aviso de voz; no inventa respuestas ni asume compromisos no autorizados.
- Si no puede resolver una solicitud, intenta consultar a Giovanni mediante notificación y aviso de voz; si no puede contactarlo, toma un recado y termina la llamada con cortesía.
- No se almacena audio ni transcripción completa de llamadas por defecto.
- Si no hay audio bidireccional, Katya no contesta automáticamente ni presenta la función como operativa.
- No se modifica `main` ni se fusiona esta rama sin autorización explícita.
