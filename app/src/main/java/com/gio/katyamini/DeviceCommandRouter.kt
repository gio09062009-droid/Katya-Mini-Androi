package com.gio.katyamini

import android.content.Context
import android.media.AudioManager

object DeviceCommandRouter {
    private val setVolume = Regex(
        """^(?:pon[eé]|pon|ajust[aá]|establec[eé])[ ]+(?:el[ ]+)?volumen[ ]+(?:a(?:l)?[ ]*)?([0-9]{1,3})[ ]*%?$""",
        RegexOption.IGNORE_CASE
    )
    private val raiseVolume = Regex(
        """^(?:sub[ií]|sube|aument[aá])[ ]+(?:el[ ]+)?volumen$""",
        RegexOption.IGNORE_CASE
    )
    private val lowerVolume = Regex(
        """^(?:baj[aá]|baja|disminu[ií])[ ]+(?:el[ ]+)?volumen$""",
        RegexOption.IGNORE_CASE
    )

    fun tryHandle(context: Context, rawText: String): String? {
        val text = rawText.trim().lowercase()
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return null
        val setMatch = setVolume.matchEntire(text)
        val raise = raiseVolume.matches(text)
        val lower = lowerVolume.matches(text)
        if (setMatch == null && !raise && !lower) return null
        if (audio.isVolumeFixed) return "Este dispositivo no permite ajustar el volumen multimedia desde Katya."

        if (setMatch != null) {
            val percent = setMatch.groupValues[1].toIntOrNull() ?: return "No entendí el porcentaje."
            if (percent !in 0..100) return "El volumen debe estar entre 0 y 100 por ciento."
            val maximum = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val target = (maximum * percent / 100f).toInt().coerceIn(0, maximum)
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, target, AudioManager.FLAG_SHOW_UI)
            val actual = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
            val actualPercent = (actual * 100f / maximum).toInt()
            return "Volumen multimedia ajustado al $actualPercent por ciento."
        }

        audio.adjustStreamVolume(
            AudioManager.STREAM_MUSIC,
            if (raise) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,
            AudioManager.FLAG_SHOW_UI
        )
        val actual = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        val maximum = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val actualPercent = (actual * 100f / maximum).toInt()
        return if (raise) {
            "Subí el volumen multimedia. Ahora está aproximadamente al $actualPercent por ciento."
        } else {
            "Bajé el volumen multimedia. Ahora está aproximadamente al $actualPercent por ciento."
        }
    }
}
