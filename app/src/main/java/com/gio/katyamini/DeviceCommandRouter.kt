package com.gio.katyamini

import android.app.Activity
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.provider.Settings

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
    private val setBrightness = Regex(
        """^(?:pon[eé]|pon|ajust[aá]|establec[eé])[ ]+(?:el[ ]+)?brillo[ ]+(?:a(?:l)?[ ]*)?([0-9]{1,3})[ ]*%?$""",
        RegexOption.IGNORE_CASE
    )
    private val raiseBrightness = Regex(
        """^(?:sub[ií]|sube|aument[aá])[ ]+(?:el[ ]+)?brillo$""",
        RegexOption.IGNORE_CASE
    )
    private val lowerBrightness = Regex(
        """^(?:baj[aá]|baja|disminu[ií])[ ]+(?:el[ ]+)?brillo$""",
        RegexOption.IGNORE_CASE
    )

    /** Handles only explicit local settings commands; unknown text is sent to Brain. */
    fun tryHandle(activity: Activity, rawText: String): String? {
        val text = rawText.trim().lowercase()
        val setVolumeMatch = setVolume.matchEntire(text)
        val raiseVol = raiseVolume.matches(text)
        val lowerVol = lowerVolume.matches(text)
        val setBrightnessMatch = setBrightness.matchEntire(text)
        val raiseBright = raiseBrightness.matches(text)
        val lowerBright = lowerBrightness.matches(text)

        if (setBrightnessMatch != null || raiseBright || lowerBright) {
            return adjustBrightness(
                activity,
                setBrightnessMatch?.groupValues?.get(1),
                raiseBright,
                lowerBright
            )
        }

        if (setVolumeMatch == null && !raiseVol && !lowerVol) return null
        val audio = activity.getSystemService(Activity.AUDIO_SERVICE) as? AudioManager
            ?: return "No pude acceder al control de volumen."
        if (audio.isVolumeFixed) {
            return "Este dispositivo no permite ajustar el volumen multimedia desde Katya."
        }

        if (setVolumeMatch != null) {
            val percent = setVolumeMatch.groupValues[1].toIntOrNull()
                ?: return "No entendí el porcentaje de volumen."
            if (percent !in 0..100) return "El volumen debe estar entre 0 y 100 por ciento."
            val maximum = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val target = (maximum * percent / 100f).toInt().coerceIn(0, maximum)
            audio.setStreamVolume(
                AudioManager.STREAM_MUSIC,
                target,
                AudioManager.FLAG_SHOW_UI
            )
            val actual = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
            val actualPercent = (actual * 100f / maximum).toInt()
            return "Volumen multimedia ajustado al $actualPercent por ciento."
        }

        audio.adjustStreamVolume(
            AudioManager.STREAM_MUSIC,
            if (raiseVol) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,
            AudioManager.FLAG_SHOW_UI
        )
        val actual = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        val maximum = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val actualPercent = (actual * 100f / maximum).toInt()
        return if (raiseVol) {
            "Subí el volumen multimedia. Ahora está aproximadamente al $actualPercent por ciento."
        } else {
            "Bajé el volumen multimedia. Ahora está aproximadamente al $actualPercent por ciento."
        }
    }

    private fun adjustBrightness(
        activity: Activity,
        requestedPercent: String?,
        raise: Boolean,
        lower: Boolean
    ): String {
        if (!Settings.System.canWrite(activity)) {
            val intent = Intent(
                Settings.ACTION_MANAGE_WRITE_SETTINGS,
                Uri.parse("package:${activity.packageName}")
            )
            activity.startActivity(intent)
            return "Android necesita que habilites Modificar ajustes del sistema para controlar el brillo. Activá Katya Mini y repetí la orden."
        }

        val mode = Settings.System.getInt(
            activity.contentResolver,
            Settings.System.SCREEN_BRIGHTNESS_MODE,
            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
        )
        if (mode == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC) {
            return "El brillo automático está activo. No lo voy a desactivar por mi cuenta; cambiá a brillo manual y repetí la orden."
        }

        val current = Settings.System.getInt(
            activity.contentResolver,
            Settings.System.SCREEN_BRIGHTNESS,
            128
        )
        val target = if (requestedPercent != null) {
            val percent = requestedPercent.toIntOrNull()
                ?: return "No entendí el porcentaje de brillo."
            if (percent !in 0..100) return "El brillo debe estar entre 0 y 100 por ciento."
            (percent * 255 / 100).coerceIn(13, 255)
        } else {
            (current + if (raise) 26 else -26).coerceIn(13, 255)
        }

        val written = Settings.System.putInt(
            activity.contentResolver,
            Settings.System.SCREEN_BRIGHTNESS,
            target
        )
        if (!written) return "Android no permitió cambiar el brillo."
        val actualPercent = (target * 100f / 255f).toInt()
        return "Brillo ajustado aproximadamente al $actualPercent por ciento."
    }
}
