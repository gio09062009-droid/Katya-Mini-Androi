package com.gio.katyamini

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle

/** Solicita permisos en primer plano; la orden debe repetirse después de concederlos. */
class KatyaPermissionActivity : Activity() {
    companion object {
        fun ensure(context: Context, vararg permissions: String): Boolean {
            val missing = permissions.distinct().filter {
                context.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
            }
            if (missing.isEmpty()) return true
            return try {
                context.startActivity(
                    Intent(context, KatyaPermissionActivity::class.java)
                        .putExtra(EXTRA_PERMISSIONS, missing.toTypedArray())
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                false
            } catch (_: Exception) {
                false
            }
        }

        private const val EXTRA_PERMISSIONS = "permissions"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val wanted = intent.getStringArrayExtra(EXTRA_PERMISSIONS)
        if (wanted.isNullOrEmpty()) {
            finish()
            return
        }
        requestPermissions(wanted, REQUEST_CODE)
    }

    @Deprecated("Deprecated in Android 13; retained for minSdk 26 compatibility")
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_CODE) finish()
    }

    private companion object {
        const val REQUEST_CODE = 160
    }
}
