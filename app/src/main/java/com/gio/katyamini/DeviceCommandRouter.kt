package com.gio.katyamini

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.provider.Settings
import android.provider.MediaStore
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.text.Normalizer

object DeviceCommandRouter {
    private val setVolume = Regex("""^(?:pon[eé]|pon|ajust[aá]|establec[eé])[ ]+(?:el[ ]+)?volumen[ ]+(?:a(?:l)?[ ]*)?([0-9]{1,3})[ ]*%?$""", RegexOption.IGNORE_CASE)
    private val raiseVolume = Regex("""^(?:sub[ií]|sube|aument[aá])[ ]+(?:el[ ]+)?volumen$""", RegexOption.IGNORE_CASE)
    private val lowerVolume = Regex("""^(?:baj[aá]|baja|disminu[ií])[ ]+(?:el[ ]+)?volumen$""", RegexOption.IGNORE_CASE)
    private val setBrightness = Regex("""^(?:pon[eé]|pon|ajust[aá]|establec[eé])[ ]+(?:el[ ]+)?brillo[ ]+(?:a(?:l)?[ ]*)?([0-9]{1,3})[ ]*%?$""", RegexOption.IGNORE_CASE)
    private val raiseBrightness = Regex("""^(?:sub[ií]|sube|aument[aá])[ ]+(?:el[ ]+)?brillo$""", RegexOption.IGNORE_CASE)
    private val lowerBrightness = Regex("""^(?:baj[aá]|baja|disminu[ií])[ ]+(?:el[ ]+)?brillo$""", RegexOption.IGNORE_CASE)
    private val openApp = Regex("""^(?:abr[eéi]|abrime|abrir|inici[aá]|iniciame)[ ]+(?:la[ ]+)?(?:app[ ]+de[ ]+|aplicaci[oó]n[ ]+de[ ]+)?(.+)$""", RegexOption.IGNORE_CASE)
    private val webSearch = Regex("""^(?:busc[aá](?:[ ]+en[ ]+internet)?|google[aá]|buscame)[ ]+(.+)$""", RegexOption.IGNORE_CASE)

    private val appPackages = mapOf(
        "whatsapp" to "com.whatsapp",
        "youtube" to "com.google.android.youtube",
        "chrome" to "com.android.chrome",
        "google" to "com.google.android.googlequicksearchbox",
        "instagram" to "com.instagram.android",
        "tiktok" to "com.zhiliaoapp.musically",
        "maps" to "com.google.android.apps.maps",
        "mapas" to "com.google.android.apps.maps",
        "gmail" to "com.google.android.gm",
        "play store" to "com.android.vending",
        "tienda play" to "com.android.vending",
        "spotify" to "com.spotify.music",
        "fotos" to "com.google.android.apps.photos",
        "google fotos" to "com.google.android.apps.photos",
        "archivos" to "com.google.android.documentsui",
        "reloj" to "com.google.android.deskclock"
    )

    /** Only explicit, non-destructive local commands are handled here. */
    fun tryHandle(context: Context, rawText: String): String? {
        // Preserve URL case: paths and query parameters can be case-sensitive.
        val raw = rawText.trim()
        if (raw.isEmpty()) return null
        val siteMatch = Regex(
            """^(?:abr[eéi]|abrir|entra a|navega a|anda a)\s+((?:https?://)?(?:[A-Za-z0-9-]+\.)+[A-Za-z]{2,}(?::[0-9]{1,5})?(?:[/?#][^\s]*)?)$""",
            RegexOption.IGNORE_CASE
        ).matchEntire(raw)
        if (siteMatch != null) {
            val supplied = siteMatch.groupValues[1]
            val candidate = if (supplied.startsWith("http://", true) || supplied.startsWith("https://", true)) supplied else "https://$supplied"
            val uri = runCatching { Uri.parse(candidate) }.getOrNull()
            if (uri != null && uri.scheme in setOf("http", "https") && !uri.host.isNullOrBlank()) {
                return launchIntent(context, Intent(Intent.ACTION_VIEW, uri), "Abrí $candidate")
            }
            return "La dirección web no parece válida."
        }
        val text = raw.lowercase()
        val normalizedCommand = normalize(text)
        KatyaCalls.tryHandle(context, normalizedCommand)?.let { return it }
        KatyaDialer.tryHandle(context, normalizedCommand)?.let { return it }
        if (normalizedCommand in setOf(
                "que ves", "que ves en pantalla", "lee la pantalla",
                "lee mi pantalla", "que hay en pantalla", "describe la pantalla"
            )
        ) {
            return KatyaKeyboardAccessibilityService.readVisibleScreen()
        }

        val clickMatch = Regex("""^(?:toca|pulsa|presiona|apreta) (.+)$""").matchEntire(normalizedCommand)
        if (clickMatch != null) {
            return KatyaKeyboardAccessibilityService.clickVisibleLabel(clickMatch.groupValues[1])
        }

        val typeMatch = Regex("""^(?:escribe|escribi|escribime|escribir) (.+)$""").matchEntire(normalizedCommand)
        if (typeMatch != null) {
            return KatyaKeyboardAccessibilityService.typeIntoFocusedField(typeMatch.groupValues[1])
        }

        when (normalizedCommand) {
            "volver atras", "volver", "atras", "retroceder" ->
                return performNavigation(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK, "Volví a la pantalla anterior.")
            "ir al inicio", "anda al inicio", "inicio", "pantalla principal", "volver al inicio" ->
                return performNavigation(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME, "Volví a la pantalla de inicio.")
            "mostrar aplicaciones recientes", "abrir recientes", "ver recientes" ->
                return performNavigation(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_RECENTS, "Abrí las aplicaciones recientes.")
        }
        if (normalize(text) in setOf("abrir ajustes", "abrir configuracion", "abrir configuraciones")) {
            return launchIntent(context, Intent(Settings.ACTION_SETTINGS), "Abrí los ajustes del teléfono.")
        }
        if (normalize(text) in setOf("abrir camara", "abrir la camara")) {
            return launchIntent(context, Intent(MediaStore.ACTION_IMAGE_CAPTURE), "Abrí la cámara. La foto solo se toma si vos lo indicás.")
        }

        val search = webSearch.matchEntire(text)
        if (search != null) {
            val query = search.groupValues[1].trim()
            if (query.isBlank()) return "Decime qué querés que busque."
            val encoded = URLEncoder.encode(query, StandardCharsets.UTF_8.name())
            return launchIntent(context, Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + encoded)), "Abrí una búsqueda web de: " + query)
        }
        val app = openApp.matchEntire(text)
        if (app != null) return openNamedApp(context, normalize(app.groupValues[1]))

        val setVolumeMatch = setVolume.matchEntire(text)
        val raiseVol = raiseVolume.matches(text)
        val lowerVol = lowerVolume.matches(text)
        val setBrightnessMatch = setBrightness.matchEntire(text)
        val raiseBright = raiseBrightness.matches(text)
        val lowerBright = lowerBrightness.matches(text)
        if (setBrightnessMatch != null || raiseBright || lowerBright) {
            return adjustBrightness(context, setBrightnessMatch?.groupValues?.get(1), raiseBright, lowerBright)
        }
        if (setVolumeMatch == null && !raiseVol && !lowerVol) return null
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return "No pude acceder al control de volumen."
        if (audio.isVolumeFixed) return "Este dispositivo no permite ajustar el volumen multimedia desde Katya."
        if (setVolumeMatch != null) {
            val percent = setVolumeMatch.groupValues[1].toIntOrNull() ?: return "No entendí el porcentaje de volumen."
            if (percent !in 0..100) return "El volumen debe estar entre 0 y 100 por ciento."
            val maximum = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            val target = (maximum * percent / 100f).toInt().coerceIn(0, maximum)
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, target, AudioManager.FLAG_SHOW_UI)
            val actual = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
            return "Volumen multimedia ajustado al " + (actual * 100f / maximum).toInt() + " por ciento."
        }
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (raiseVol) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
        val actual = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        val maximum = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val percent = (actual * 100f / maximum).toInt()
        return if (raiseVol) "Subí el volumen multimedia. Ahora está aproximadamente al " + percent + " por ciento."
        else "Bajé el volumen multimedia. Ahora está aproximadamente al " + percent + " por ciento."
    }

    private fun openNamedApp(context: Context, name: String): String {
        val packageName = appPackages[name]
        if (packageName != null) {
            val launch = context.packageManager.getLaunchIntentForPackage(packageName)
                ?: return "No encontré " + name + " instalado en este teléfono."
            return launchIntent(context, launch, "Abrí " + name + ".")
        }
        return when (name) {
            "telefono", "llamadas" -> launchIntent(context, Intent(Intent.ACTION_DIAL), "Abrí el marcador. No inicié ninguna llamada.")
            "mensajes", "sms" -> launchIntent(context, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MESSAGING), "Abrí la aplicación de mensajes.")
            else -> openInstalled(context, name)
                ?: "Todavía no tengo configurada la apertura directa de «" + name + "». Puedo abrir WhatsApp, YouTube, Chrome, Google, Instagram, TikTok, Maps, Gmail, Play Store, Spotify, Fotos y Archivos."
        }
    }

    /** Opens an installed launcher app only when its visible label matches exactly. */
    private fun openInstalled(context: Context, name: String): String? {
        val pm = context.packageManager
        val query = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val match = pm.queryIntentActivities(query, 0)
            .firstOrNull { normalize(it.loadLabel(pm).toString()) == name } ?: return null
        val launch = pm.getLaunchIntentForPackage(match.activityInfo.packageName) ?: return null
        return launchIntent(context, launch, "Abrí " + match.loadLabel(pm) + ".")
    }

    private fun launchIntent(context: Context, intent: Intent, success: String): String {
        return try {
            if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (intent.resolveActivity(context.packageManager) == null) "No encontré una aplicación compatible para realizar esa acción."
            else {
                context.startActivity(intent)
                success
            }
        } catch (_: Exception) {
            "Android no permitió abrir esa aplicación."
        }
    }

    private fun performNavigation(action: Int, success: String): String {
        return if (KatyaKeyboardAccessibilityService.performDeviceAction(action)) success
        else "Para usar esa acción, Android necesita que habilites el servicio de accesibilidad de Katya Mini."
    }

    private fun normalize(value: String): String =
        Normalizer.normalize(value.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun adjustBrightness(context: Context, requestedPercent: String?, raise: Boolean, lower: Boolean): String {
        if (!Settings.System.canWrite(context)) {
            val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:" + context.packageName))
            if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return try {
                context.startActivity(intent)
                "Android necesita que habilites Modificar ajustes del sistema para controlar el brillo. Activá Katya Mini y repetí la orden."
            } catch (_: Exception) {
                "Android necesita el permiso Modificar ajustes del sistema para controlar el brillo."
            }
        }
        val mode = Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        if (mode == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC) return "El brillo automático está activo. No lo voy a desactivar por mi cuenta; cambiá a brillo manual y repetí la orden."
        val current = Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
        val target = if (requestedPercent != null) {
            val percent = requestedPercent.toIntOrNull() ?: return "No entendí el porcentaje de brillo."
            if (percent !in 0..100) return "El brillo debe estar entre 0 y 100 por ciento."
            (percent * 255 / 100).coerceIn(13, 255)
        } else (current + if (raise) 26 else -26).coerceIn(13, 255)
        if (!Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, target)) return "Android no permitió cambiar el brillo."
        return "Brillo ajustado aproximadamente al " + (target * 100f / 255f).toInt() + " por ciento."
    }
}
