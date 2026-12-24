package com.gio.katyamini

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.telecom.TelecomManager

/** Salida de llamadas con confirmación explícita y caducidad de estado. */
object KatyaDialer {
    private const val TTL_MS = 60_000L
    private val request = Regex("^(?:llama|llamar|llamale|llamame)(?: al| a)? (.+)$")
    private var pending: Pair<String, String>? = null
    private var options: List<Pair<String, String>> = emptyList()
    private var pendingAt = 0L

    @Synchronized
    fun tryHandle(context: Context, text: String): String? {
        expirePending()
        if (text in setOf("cancelar", "cancelar llamada", "no")) {
            if (pending != null || options.isNotEmpty()) {
                clearPending()
                return "Listo, no llamo."
            }
            return null
        }
        if (text in setOf("confirmar", "confirmar llamada")) {
            val target = pending ?: return null
            clearPending()
            return place(context, target.second, target.first)
        }
        val choice = Regex("^(?:opcion|opción|numero|número) ([1-5])$").matchEntire(text)
        if (choice != null && options.isNotEmpty()) {
            val index = choice.groupValues[1].toInt() - 1
            val selected = options.getOrNull(index) ?: return "Esa opción no existe. Elegí un número de la lista."
            options = emptyList()
            pending = selected
            pendingAt = SystemClock.elapsedRealtime()
            return "¿Llamo a ${selected.first} (${selected.second})? Decí «confirmar» o «cancelar»."
        }

        val target = request.matchEntire(text)?.groupValues?.get(1)?.trim() ?: return null
        clearPending()
        val compact = target.replace(Regex("[ ().-]"), "")
        val found = if (compact.matches(Regex("\\+?[0-9]{3,15}"))) {
            listOf(target to compact)
        } else {
            if (!KatyaPermissionActivity.ensure(context, Manifest.permission.READ_CONTACTS)) {
                return "Necesito permiso de contactos. Concedelo y repetí la orden."
            }
            search(context, target)
        }
        if (found.isEmpty()) return "No encontré «$target» en tus contactos."
        if (found.size > 1) {
            options = found.take(5)
            pendingAt = SystemClock.elapsedRealtime()
            return "Encontré varias coincidencias:\n" +
                options.mapIndexed { i, item -> "${i + 1}. ${item.first}: ${item.second}" }.joinToString("\n") +
                "\nDecime «opción 1», «opción 2» y así sucesivamente."
        }
        pending = found[0]
        pendingAt = SystemClock.elapsedRealtime()
        return "¿Llamo a ${found[0].first} (${found[0].second})? Decí «confirmar» o «cancelar»."
    }

    @Synchronized
    private fun expirePending() {
        if ((pending != null || options.isNotEmpty()) &&
            SystemClock.elapsedRealtime() - pendingAt >= TTL_MS
        ) clearPending()
    }

    private fun clearPending() {
        pending = null
        options = emptyList()
        pendingAt = 0L
    }

    private fun canonical(number: String): String {
        val digits = number.filter { it.isDigit() }
        return when {
            number.startsWith("+") -> "+$digits"
            digits.startsWith("00") -> "+${digits.drop(2)}"
            digits.startsWith("595") -> "+$digits"
            digits.startsWith("0") -> "+595${digits.drop(1)}"
            else -> digits
        }
    }

    private fun search(context: Context, name: String): List<Pair<String, String>> {
        val uri = Uri.withAppendedPath(Phone.CONTENT_FILTER_URI, Uri.encode(name))
        val result = mutableListOf<Pair<String, String>>()
        context.contentResolver.query(
            uri, arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER), null, null, null
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val raw = cursor.getString(1) ?: continue
                val number = raw.replace(Regex("[^+0-9]"), "")
                if (number.isBlank() || number.any { it == '*' || it == '#' }) continue
                result.add((cursor.getString(0) ?: name) to number)
            }
        }
        return result.distinctBy { canonical(it.second) }
    }

    private fun place(context: Context, number: String, name: String): String {
        // MMI/USSD and non-phone targets are never passed to TelecomManager.
        if (number.any { !it.isDigit() && it != '+' } ||
            number.count { it == '+' } > 1 ||
            (number.contains('+') && !number.startsWith('+')) ||
            number.count { it.isDigit() } !in 3..15
        ) return "Ese número no es válido para iniciar una llamada."
        val digits = number.filter { it.isDigit() }
        val emergency = digits in setOf("911", "112", "107", "131", "132", "133")
        if (emergency) {
            return try {
                context.startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                "Abrí el marcador del sistema para que revises y confirmes el número de emergencia."
            } catch (_: Exception) {
                "No pude abrir el marcador del sistema."
            }
        }
        if (!KatyaPermissionActivity.ensure(context, Manifest.permission.CALL_PHONE)) {
            return "Necesito permiso de llamadas. Concedelo y repetí la orden."
        }
        return try {
            context.getSystemService(TelecomManager::class.java)
                .placeCall(Uri.fromParts("tel", number, null), null)
            "Pedí a Android que llame a $name."
        } catch (_: SecurityException) {
            "Android no concedió permiso para iniciar la llamada."
        } catch (_: Exception) {
            "Android no permitió iniciar la llamada."
        }
    }
}
