package com.gio.katyamini

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class MemoryRecord(
    val id: String,
    val content: String,
    val category: String
)

/**
 * Client for Katya's existing memory Worker.
 *
 * The session token is encrypted with a key held by Android Keystore.
 * This creates an Android-specific memory profile until account pairing
 * is implemented on the server; it does not yet share the Web profile.
 */
class MemoryRepository(context: Context) {
    fun hasLinkedSession(): Boolean = readToken() != null && !preferences.getBoolean(REPAIR_REQUIRED_KEY, false)

    private val appContext = context.applicationContext
    private val preferences = appContext.getSharedPreferences("katya_secure", Context.MODE_PRIVATE)

    fun loadMemories(): List<MemoryRecord> {
        val data = authorizedRequest("/v1/memories", "GET")
        val array = data.optJSONArray("memories") ?: JSONArray()
        return (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val id = item.optString("memory_id")
            val content = item.optString("content")
            if (!id.startsWith("mem_") || content.isBlank()) return@mapNotNull null
            MemoryRecord(id, content, item.optString("category", "general"))
        }
    }

    fun saveMemory(content: String): List<MemoryRecord> {
        val clean = content.trim()
        require(clean.isNotEmpty()) { "Escribí un recuerdo antes de guardarlo." }
        require(clean.length <= 4000) { "El recuerdo no puede superar los 4.000 caracteres." }
        authorizedRequest(
            "/v1/memories",
            "POST",
            JSONObject()
                .put("content", clean)
                .put("category", "mobile_user_saved")
        )
        return loadMemories()
    }

    fun deleteMemory(memoryId: String): List<MemoryRecord> {
        require(Regex("^mem_[a-f0-9]{32}$").matches(memoryId)) {
            "El identificador del recuerdo no es válido."
        }
        authorizedRequest("/v1/memories/$memoryId", "DELETE")
        return loadMemories()
    }

    private fun authorizedRequest(
        path: String,
        method: String,
        body: JSONObject? = null
    ): JSONObject {
        val existingToken = readToken()
        if (existingToken == null && preferences.getBoolean(REPAIR_REQUIRED_KEY, false)) {
            throw IllegalStateException(
                "La sesión de Katya fue revocada. Vinculá nuevamente este teléfono desde la web."
            )
        }
        val token = existingToken ?: createSession()
        val response = request(path, method, body, token)
        if (response.first == HttpURLConnection.HTTP_UNAUTHORIZED && existingToken != null) {
            clearToken()
            preferences.edit().putBoolean(REPAIR_REQUIRED_KEY, true).apply()
            throw IllegalStateException(
                "La sesión de Katya ya no es válida. Volvé a vincular este teléfono desde la web."
            )
        }
        if (response.first !in 200..299) {
            val message = response.second.optString("error")
                .ifBlank { "El servicio de memoria respondió con código ${response.first}." }
            throw IllegalStateException(message)
        }
        return response.second
    }

    /**
     * Claims a one-time code created by the Web session.
     * The old encrypted token is kept separately so legacy memories can be
     * counted and imported only after the user explicitly confirms.
     */
    fun claimPairingCode(code: String, deviceName: String = "Katya Android"): Int {
        val cleanCode = code.trim().lowercase()
        require(Regex("^[a-f0-9]{32}$").matches(cleanCode)) {
            "El código debe tener 32 caracteres hexadecimales."
        }
        val oldEncrypted = preferences.getString(TOKEN_KEY, null)
        val oldToken = readToken()
        val response = request(
            "/v1/pairings/claim",
            "POST",
            JSONObject().put("code", cleanCode).put("deviceName", deviceName),
            null
        )
        if (response.first !in 200..299) {
            throw IllegalStateException(
                response.second.optString("error").ifBlank { "No se pudo vincular este teléfono." }
            )
        }
        val newToken = response.second.optString("token")
        if (!Regex("^[a-fA-F0-9]{64}$").matches(newToken)) {
            throw IllegalStateException("El servidor devolvió una sesión de dispositivo inválida.")
        }
        if (!oldEncrypted.isNullOrBlank()) {
            preferences.edit().putString(LEGACY_TOKEN_KEY, oldEncrypted).apply()
        }
        writeToken(newToken)
        preferences.edit().remove(REPAIR_REQUIRED_KEY).apply()

        if (oldToken == null) return 0
        val legacyResponse = request("/v1/memories", "GET", null, oldToken)
        if (legacyResponse.first !in 200..299) {
            throw IllegalStateException(
                "El teléfono quedó vinculado, pero no pude contar los recuerdos antiguos."
            )
        }
        return legacyResponse.second.optJSONArray("memories")?.length() ?: 0
    }

    /** Imports old Android memories only when the user presses the import button. */
    fun migrateLegacyMemories(): List<MemoryRecord> {
        val legacyToken = readToken(LEGACY_TOKEN_KEY)
            ?: return loadMemories()
        val oldResponse = request("/v1/memories", "GET", null, legacyToken)
        if (oldResponse.first !in 200..299) {
            throw IllegalStateException("No pude leer los recuerdos antiguos para importarlos.")
        }
        val oldArray = oldResponse.second.optJSONArray("memories") ?: JSONArray()
        val current = loadMemories()
        val known = current.map { it.content.trim().lowercase().replace(Regex("\\s+"), " ") }.toMutableSet()
        for (index in 0 until oldArray.length()) {
            val item = oldArray.optJSONObject(index) ?: continue
            val content = item.optString("content").trim()
            val normalized = content.lowercase().replace(Regex("\\s+"), " ")
            if (content.isBlank() || !known.add(normalized)) continue
            authorizedRequest(
                "/v1/memories",
                "POST",
                JSONObject().put("content", content).put("category", "legacy_import")
            )
        }
        preferences.edit().remove(LEGACY_TOKEN_KEY).apply()
        return loadMemories()
    }

    private fun createSession(): String {
        val response = request("/v1/session", "POST", JSONObject(), null)
        if (response.first !in 200..299) {
            val message = response.second.optString("error")
                .ifBlank { "No se pudo crear la sesión de memoria." }
            throw IllegalStateException(message)
        }
        val token = response.second.optString("token")
        if (!Regex("^[a-fA-F0-9]{64}$").matches(token)) {
            throw IllegalStateException("El servicio de memoria devolvió una sesión inválida.")
        }
        writeToken(token)
        return token
    }

    private fun request(
        path: String,
        method: String,
        body: JSONObject?,
        token: String?
    ): Pair<Int, JSONObject> {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL("$BASE_URL$path").openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 12_000
                readTimeout = 15_000
                setRequestProperty("Accept", "application/json")
                if (body != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
                if (!token.isNullOrBlank()) {
                    setRequestProperty("Authorization", "Bearer $token")
                }
            }
            if (body != null) {
                connection.outputStream.use { output ->
                    output.write(body.toString().toByteArray(Charsets.UTF_8))
                }
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            status to JSONObject(text.ifBlank { "{}" })
        } catch (error: Exception) {
            throw IllegalStateException(
                when (error) {
                    is java.net.SocketTimeoutException -> "La memoria tardó demasiado en responder."
                    is java.net.UnknownHostException -> "No se encontró el servidor de memoria. Revisá internet."
                    else -> "No se pudo conectar con la memoria de Katya."
                },
                error
            )
        } finally {
            connection?.disconnect()
        }
    }

    private fun readToken(key: String = TOKEN_KEY): String? {
        val encrypted = preferences.getString(key, null) ?: return null
        return try {
            val packed = Base64.decode(encrypted, Base64.NO_WRAP)
            if (packed.size <= GCM_IV_BYTES) throw IllegalStateException("La sesión cifrada está incompleta.")
            val iv = packed.copyOfRange(0, GCM_IV_BYTES)
            val ciphertext = packed.copyOfRange(GCM_IV_BYTES, packed.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(ciphertext), Charsets.UTF_8)
        } catch (_: Exception) {
            clearToken(key)
            if (key == TOKEN_KEY) {
                preferences.edit().putBoolean(REPAIR_REQUIRED_KEY, true).apply()
            }
            null
        }
    }

    private fun writeToken(token: String) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.iv + cipher.doFinal(token.toByteArray(Charsets.UTF_8))
        preferences.edit()
            .putString(TOKEN_KEY, Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .apply()
    }

    private fun clearToken(key: String = TOKEN_KEY) {
        preferences.edit().remove(key).apply()
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private companion object {
        const val BASE_URL = "https://katia-memory.gio09062009.workers.dev"
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_ALIAS = "katya_memory_session_v1"
        const val TOKEN_KEY = "memory_session_ciphertext"
        const val LEGACY_TOKEN_KEY = "memory_session_legacy_ciphertext"
        const val REPAIR_REQUIRED_KEY = "memory_session_repair_required"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val GCM_IV_BYTES = 12
    }
}
