package com.gio.katyamini

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.KeyStore
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec

object KatyaDeviceIdentity {
    private const val KEY_ALIAS = "katya-mini-device-p256-v1"
    private const val BRAIN_URL = "https://katia-braine.gio09062009.workers.dev"
    private val conversationHistory = mutableListOf<JSONObject>()
    @Volatile private var devicePaired = false

    private data class DeviceKey(val privateKey: PrivateKey, val publicKeySpki: String)

    private fun base64Url(bytes: ByteArray): String =
        Base64.encodeToString(
            bytes,
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )

    private fun getOrCreateDeviceKey(): DeviceKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (!store.containsAlias(KEY_ALIAS)) {
            val generator = KeyPairGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_EC,
                "AndroidKeyStore"
            )
            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY
            )
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256)
                .setUserAuthenticationRequired(false)
                .build()
            generator.initialize(spec)
            generator.generateKeyPair()
        }

        val privateKey = store.getKey(KEY_ALIAS, null) as? PrivateKey
            ?: throw IllegalStateException("No se pudo recuperar la clave privada del teléfono.")
        val publicKey = store.getCertificate(KEY_ALIAS)?.publicKey
            ?: throw IllegalStateException("No se pudo recuperar la clave pública del teléfono.")
        return DeviceKey(privateKey, base64Url(publicKey.encoded))
    }

    private fun post(path: String, body: JSONObject, requireOk: Boolean = true): JSONObject {
        val connection = (URL(BRAIN_URL + path).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 10_000
            readTimeout = 15_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Cache-Control", "no-store")
        }
        try {
            connection.outputStream.use {
                it.write(body.toString().toByteArray(StandardCharsets.UTF_8))
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val raw = stream?.bufferedReader(StandardCharsets.UTF_8)?.use { it.readText() }.orEmpty()
            val response = try { JSONObject(raw) } catch (_: Exception) {
                throw IllegalStateException("Katya Brain devolvió una respuesta que no es JSON (HTTP $status).")
            }
            if (status !in 200..299 || (requireOk && !response.optBoolean("ok")) || response.has("error")) {
                throw IllegalStateException(
                    response.optString("error").ifBlank { "La conexión segura falló (HTTP $status)." }
                )
            }
            return response
        } finally {
            connection.disconnect()
        }
    }

    private fun derEcdsaToP1363(der: ByteArray): ByteArray {
        var offset = 0
        require(der.size >= 8 && der[offset++].toInt() == 0x30) {
            "La firma ECDSA no tiene formato DER."
        }
        val sequenceLength = der[offset++].toInt() and 0xff
        require(sequenceLength == der.size - offset) { "Longitud DER inválida." }

        fun readInteger(): ByteArray {
            require(der[offset++].toInt() == 0x02) { "Entero ECDSA inválido." }
            val length = der[offset++].toInt() and 0xff
            require(length in 1..33 && offset + length <= der.size) { "Longitud ECDSA inválida." }
            var value = der.copyOfRange(offset, offset + length)
            offset += length
            while (value.size > 32 && value[0] == 0.toByte()) value = value.copyOfRange(1, value.size)
            require(value.size <= 32) { "Componente ECDSA demasiado grande." }
            return ByteArray(32).also { value.copyInto(it, 32 - value.size) }
        }

        val r = readInteger()
        val s = readInteger()
        require(offset == der.size) { "La firma ECDSA contiene datos adicionales." }
        return r + s
    }

    private fun signMessage(privateKey: PrivateKey, message: String): String {
        val signer = Signature.getInstance("SHA256withECDSA")
        signer.initSign(privateKey)
        signer.update(message.toByteArray(StandardCharsets.UTF_8))
        return base64Url(derEcdsaToP1363(signer.sign()))
    }

    private fun canonicalJson(value: Any?): String = when (value) {
        is JSONObject -> {
            val keys = value.keys().asSequence().toList().sorted()
            keys.joinToString(prefix = "{", postfix = "}") { key ->
                JSONObject.quote(key) + ":" + canonicalJson(value.get(key))
            }
        }
        is org.json.JSONArray -> {
            (0 until value.length()).joinToString(prefix = "[", postfix = "]") { index ->
                canonicalJson(value.get(index))
            }
        }
        JSONObject.NULL -> "null"
        is String -> JSONObject.quote(value)
        is Number, is Boolean -> value.toString()
        null -> "null"
        else -> throw IllegalArgumentException("Tipo JSON no admitido en la firma.")
    }

    private fun contextHash(targetPath: String, payload: JSONObject): String {
        val envelope = JSONObject()
            .put("method", "POST")
            .put("path", targetPath)
            .put("payload", JSONObject(payload.toString()))
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(canonicalJson(envelope).toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { byte ->
            (byte.toInt() and 0xff).toString(16).padStart(2, '0')
        }
    }

    private fun createDeviceProof(key: DeviceKey, targetPath: String, payload: JSONObject): JSONObject {
        val challengeRequest = JSONObject()
            .put("publicKeySpki", key.publicKeySpki)
            .put("targetPath", targetPath)
            .put("payload", if (targetPath == "/mobile/chat") JSONObject() else JSONObject(payload.toString()))
        if (targetPath == "/mobile/chat") {
            challengeRequest.put("contextHash", contextHash(targetPath, payload))
        }

        val challenge = post("/identity/challenge", challengeRequest)
        val challengeId = challenge.optString("challengeId")
        val message = challenge.optString("message")
        if (challengeId.isBlank() || message.isBlank()) {
            throw IllegalStateException("El desafío de Katya Brain está incompleto.")
        }

        return JSONObject()
            .put("challengeId", challengeId)
            .put("publicKeySpki", key.publicKeySpki)
            .put("signature", signMessage(key.privateKey, message))
    }

    /** Pairs this Android installation with Brain using the existing one-use P-256 challenge. */
    fun pairAndVerify(): String {
        val key = getOrCreateDeviceKey()
        val proof = createDeviceProof(key, "/skills/installed", JSONObject())
        val verified = post("/skills/installed", JSONObject().put("deviceProof", proof))
        val count = verified.optJSONArray("skills")?.length() ?: 0
        devicePaired = true
        return "Teléfono vinculado y verificado. Skills disponibles: $count."
    }

    /** Sends one user turn to the mobile-only endpoint; every turn uses a fresh signed challenge. */
    @Synchronized
    fun chat(userText: String): String {
        val text = userText.trim().take(4000)
        require(text.isNotEmpty()) { "Escribí un mensaje antes de enviar." }
        if (!devicePaired) pairAndVerify()
        val key = getOrCreateDeviceKey()
        conversationHistory.add(JSONObject().put("role", "user").put("content", text))
        while (conversationHistory.size > 18) conversationHistory.removeAt(0)
        val messages = org.json.JSONArray()
        conversationHistory.forEach { messages.put(JSONObject(it.toString())) }
        val request = JSONObject()
            .put("provider", "auto")
            .put("task", "chat")
            .put("messages", messages)
        val proof = createDeviceProof(key, "/mobile/chat", request)
        request.put("deviceProof", proof)
        try {
            val response = post("/mobile/chat", request, requireOk = false)
            val reply = response.optString("reply").trim()
            if (reply.isEmpty()) {
                throw IllegalStateException("Katya Brain respondió sin texto.")
            }
            conversationHistory.add(JSONObject().put("role", "assistant").put("content", reply.take(8000)))
            while (conversationHistory.size > 18) conversationHistory.removeAt(0)
            return reply.take(8000)
        } catch (error: Exception) {
            if (conversationHistory.isNotEmpty() &&
                conversationHistory.last().optString("role") == "user"
            ) conversationHistory.removeAt(conversationHistory.lastIndex)
            throw error
        }
    }
}
