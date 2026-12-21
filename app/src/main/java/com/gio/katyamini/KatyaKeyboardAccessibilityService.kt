package com.gio.katyamini

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import android.graphics.Rect

class KatyaKeyboardAccessibilityService : AccessibilityService() {
    companion object {
        @Volatile private var activeInstance: KatyaKeyboardAccessibilityService? = null

        fun performDeviceAction(action: Int): Boolean {
            return activeInstance?.performGlobalAction(action) == true
        }
    }

    private var lastVisible = false
    private var lastHeight = 0

    override fun onServiceConnected() {
        super.onServiceConnected()
        activeInstance = this
        reportCurrentIme()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        reportCurrentIme()
    }

    private fun reportCurrentIme() {
        val imeWindow = try {
            windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD }
        } catch (_: Exception) {
            null
        }
        val bounds = Rect()
        val visible = imeWindow != null
        if (imeWindow != null) {
            try { imeWindow.getBoundsInScreen(bounds) } catch (_: Exception) {}
        }
        val height = if (visible) bounds.height().coerceAtLeast(0) else 0
        if (visible != lastVisible || height != lastHeight) {
            lastVisible = visible
            lastHeight = height
            FloatingKatyaService.reportImeWindow(visible, height)
        }
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        if (activeInstance === this) activeInstance = null
        super.onDestroy()
    }
}
