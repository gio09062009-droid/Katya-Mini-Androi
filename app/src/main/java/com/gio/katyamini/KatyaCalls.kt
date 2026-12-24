package com.gio.katyamini

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import android.util.Log

/** Control manual de llamadas. No accede, graba ni transmite audio de llamadas. */
object KatyaCalls {
    private var confirmingUntil = 0L

    private fun permitted(context: Context): Boolean = KatyaPermissionActivity.ensure(
        context, Manifest.permission.READ_PHONE_STATE, Manifest.permission.ANSWER_PHONE_CALLS
    )

    fun tryHandle(context: Context, text: String): String? {
        val now = System.currentTimeMillis()
        when (text) {
            "activar contestado automatico" ->
                return "El contestado automático todavía no está habilitado: no pude verificar de forma segura la detección de llamadas en espera en este teléfono. Por ahora puedo contestar cuando me lo pidas."
            "confirmar contestado" ->
                return "El contestado automático no está disponible en esta versión."
            "desactivar contestado automatico" ->
                return "El contestado automático está deshabilitado."
            "contestar", "contesta", "atende", "atender" -> {
                if (!permitted(context)) return "Necesito permisos de teléfono. Concedelos y repetí la orden."
                return if (answer(context)) "Pedí a Android que conteste la llamada."
                else "No hay una llamada entrante que pueda contestar."
            }
            "cortar", "cortar llamada", "colgar", "corta la llamada" -> {
                if (!permitted(context)) return "Necesito permisos de teléfono. Concedelos y repetí la orden."
                if (Build.VERSION.SDK_INT < 28) return "Cortar llamadas requiere Android 9 o superior."
                return try {
                    @Suppress("DEPRECATION")
                    val ended = context.getSystemService(TelecomManager::class.java).endCall()
                    if (ended) "Pedí a Android que finalice la llamada."
                    else "Android no informó una llamada que pueda finalizar."
                } catch (e: SecurityException) {
                    Log.w("KatyaCalls", "Android rechazó finalizar la llamada", e)
                    "Android no permitió finalizar la llamada."
                } catch (_: Exception) {
                    "No pude finalizar la llamada."
                }
            }
        }
        return null
    }

    @Suppress("DEPRECATION")
    fun answer(context: Context): Boolean {
        if (context.checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) != PackageManager.PERMISSION_GRANTED ||
            context.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED
        ) return false
        return try {
            val state = context.getSystemService(TelephonyManager::class.java).callState
            if (state != TelephonyManager.CALL_STATE_RINGING) false
            else {
                context.getSystemService(TelecomManager::class.java).acceptRingingCall()
                true
            }
        } catch (e: SecurityException) {
            Log.e("KatyaCalls", "Android rechazó contestar", e)
            false
        } catch (_: Exception) {
            false
        }
    }
}
