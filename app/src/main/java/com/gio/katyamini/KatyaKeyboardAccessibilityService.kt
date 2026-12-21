package com.gio.katyamini

import android.accessibilityservice.AccessibilityService
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.graphics.Rect
import java.text.Normalizer

class KatyaKeyboardAccessibilityService : AccessibilityService() {
    companion object {
        @Volatile private var activeInstance: KatyaKeyboardAccessibilityService? = null

        fun performDeviceAction(action: Int): Boolean =
            activeInstance?.performGlobalAction(action) == true

        fun readVisibleScreen(): String =
            activeInstance?.readVisibleScreenInternal()
                ?: "No tengo acceso a la pantalla. Activá el servicio de Accesibilidad de Katya Mini."

        fun clickVisibleLabel(label: String): String =
            activeInstance?.clickVisibleLabelInternal(label)
                ?: "No tengo acceso a los controles de pantalla. Activá Accesibilidad."

        fun typeIntoFocusedField(value: String): String =
            activeInstance?.typeIntoFocusedFieldInternal(value)
                ?: "No tengo acceso al campo de escritura. Activá Accesibilidad."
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
        } catch (_: Exception) { null }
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

    /** Prefer the foreground app window, never Katya's own floating chat window. */
    private fun externalAppRoot(): AccessibilityNodeInfo? {
        return try {
            windows.firstOrNull { window ->
                window.type == AccessibilityWindowInfo.TYPE_APPLICATION &&
                    window.root?.let { root ->
                        root.packageName?.toString() != packageName && root.isVisibleToUser
                    } == true
            }?.root
        } catch (_: Exception) {
            null
        }
    }

    private fun readVisibleScreenInternal(): String {
        val root = externalAppRoot()
            ?: return "No puedo leer esta pantalla ahora. Puede ser una pantalla protegida o una ventana del sistema."
        val lines = LinkedHashSet<String>()
        collectVisibleLabels(root, lines, 0)
        if (lines.isEmpty()) return "No encontré texto accesible en esta pantalla. Algunas aplicaciones no exponen su contenido a Accesibilidad."
        return lines.take(45).joinToString(". ").take(1800)
    }

    private fun collectVisibleLabels(node: AccessibilityNodeInfo, output: MutableSet<String>, depth: Int) {
        if (depth > 18 || output.size >= 60 || !node.isVisibleToUser) return
        if (!node.isEditable && !node.isPassword) {
            val text = node.text?.toString()?.trim().orEmpty()
            val description = node.contentDescription?.toString()?.trim().orEmpty()
            if (text.length in 2..180) output.add(text)
            if (description.length in 2..120) output.add(description)
        }
        for (index in 0 until node.childCount) {
            val child = try { node.getChild(index) } catch (_: Exception) { null } ?: continue
            collectVisibleLabels(child, output, depth + 1)
            if (output.size >= 60) break
        }
    }

    private fun clickVisibleLabelInternal(rawLabel: String): String {
        val label = rawLabel.trim()
        if (label.isBlank() || label.length > 80) return "Decime el texto visible del botón que querés tocar."
        if (isSensitiveAction(label)) {
            return "Ese control puede enviar, borrar, comprar o modificar algo importante. Por seguridad todavía no lo activo automáticamente."
        }
        val root = externalAppRoot()
            ?: return "No puedo acceder a los controles de esta pantalla."
        val target = findClickableLabel(root, label, 0)
            ?: return "No encontré un botón visible llamado «$label». Decime el texto tal como aparece."
        return if (target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) "Toqué «$label»."
        else "Android no permitió activar «$label»."
    }

    private fun findClickableLabel(node: AccessibilityNodeInfo, label: String, depth: Int): AccessibilityNodeInfo? {
        if (depth > 18 || !node.isVisibleToUser) return null
        val text = node.text?.toString()?.trim().orEmpty()
        val description = node.contentDescription?.toString()?.trim().orEmpty()
        if (normalizeLabel(text) == normalizeLabel(label) || normalizeLabel(description) == normalizeLabel(label)) {
            if (node.isClickable) return node
            var parent = node.parent
            var hops = 0
            while (parent != null && hops++ < 4) {
                if (parent.isClickable) return parent
                parent = parent.parent
            }
        }
        for (index in 0 until node.childCount) {
            val child = try { node.getChild(index) } catch (_: Exception) { null } ?: continue
            val found = findClickableLabel(child, label, depth + 1)
            if (found != null) return found
        }
        return null
    }

    private fun typeIntoFocusedFieldInternal(value: String): String {
        val text = value.take(1000)
        if (text.isBlank()) return "Decime qué texto querés escribir."
        val root = externalAppRoot()
            ?: return "No puedo acceder al campo de escritura de esta pantalla."
        val focused = findFocusedEditable(root, 0)
            ?: return "Primero seleccioná un campo de texto. No encontré un campo editable activo."
        if (focused.isPassword) return "Por seguridad, Katya no escribe en campos de contraseñas."
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        return if (focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
            "Escribí el texto en el campo seleccionado. Todavía no lo envié."
        } else "La aplicación no permitió escribir en ese campo."
    }

    private fun findFocusedEditable(node: AccessibilityNodeInfo, depth: Int): AccessibilityNodeInfo? {
        if (depth > 18 || !node.isVisibleToUser) return null
        if (node.isFocused && node.isEditable) return node
        for (index in 0 until node.childCount) {
            val child = try { node.getChild(index) } catch (_: Exception) { null } ?: continue
            val found = findFocusedEditable(child, depth + 1)
            if (found != null) return found
        }
        return null
    }

    private fun normalizeLabel(value: String): String =
        Normalizer.normalize(value.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .replace(Regex("\\s+"), " ")
            .trim()

    private fun isSensitiveAction(label: String): Boolean {
        val normalized = label.lowercase()
        val blocked = listOf(
            "enviar", "send", "publicar", "post", "eliminar", "borrar", "delete",
            "comprar", "buy", "pagar", "pay", "transferir", "transfer",
            "confirmar compra", "suscrib", "cancelar suscripcion", "cerrar cuenta",
            "remove", "desinstalar", "aceptar pago", "autorizar", "permitir", "allow",
            "aceptar", "accept", "dar acceso", "allow while using", "permitir siempre",
            "permitir una vez", "agregar al carrito", "add to cart", "iniciar sesion", "log in"
        )
        return blocked.any { normalized.contains(it) }
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        if (activeInstance === this) activeInstance = null
        super.onDestroy()
    }
}
