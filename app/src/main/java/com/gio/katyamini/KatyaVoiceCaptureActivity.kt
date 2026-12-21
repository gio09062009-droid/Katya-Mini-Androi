package com.gio.katyamini

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/** Pantalla transparente que abre el reconocedor del sistema, sin mostrar la app principal. */
class KatyaVoiceCaptureActivity : Activity() {
    companion object {
        private const val REQUEST_AUDIO = 731
        private const val REQUEST_RECOGNIZER = 732
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.RECORD_AUDIO), REQUEST_AUDIO)
        } else launchRecognizer()
    }

    private fun launchRecognizer() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            sendResult(error = "El reconocimiento de voz no está disponible en este teléfono.")
            return
        }
        val speechIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-PY")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "es-PY")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Hablale a Katya")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
        }
        try { startActivityForResult(speechIntent, REQUEST_RECOGNIZER) }
        catch (_: Exception) { sendResult(error = "No se pudo abrir el reconocimiento de voz.") }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_AUDIO) {
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) launchRecognizer()
            else sendResult(error = "Necesito permiso de micrófono para escucharte.")
        }
    }

    @Deprecated("Deprecated by Android, retained for compatibility with system speech UI")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_RECOGNIZER) return
        val spoken = if (resultCode == RESULT_OK) data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull() else null
        if (spoken.isNullOrBlank()) sendResult(error = "No te escuché bien. Probá otra vez.")
        else sendResult(text = spoken)
    }

    private fun sendResult(text: String? = null, error: String? = null) {
        sendBroadcast(
            Intent(FloatingKatyaService.ACTION_VOICE_RESULT)
                .setPackage(packageName)
                .putExtra("text", text)
                .putExtra("error", error)
        )
        finish()
    }
}
