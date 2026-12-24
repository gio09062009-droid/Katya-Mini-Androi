package com.gio.katyamini

import android.content.Context
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * Downloads the small Spanish Vosk model once and keeps it in private app storage.
 * Audio is never uploaded; only this public model archive is downloaded.
 */
object WakeWordModelInstaller {
    const val MODEL_NAME = "vosk-model-small-es-0.42"
    private const val MODEL_URL =
        "https://alphacephei.com/vosk/models/vosk-model-small-es-0.42.zip"
    private const val EXPECTED_SHA256 =
        "09b239888f633ef2f0b4e09736e3d9936acfd810bc65d53fad45261762c6511f"
    private const val MAX_ARCHIVE_BYTES = 55L * 1024L * 1024L

    @Throws(IOException::class)
    fun ensureInstalled(context: Context): File {
        val target = File(context.filesDir, MODEL_NAME)
        if (isValidModel(target)) return target

        val archive = File(context.cacheDir, "vosk-es-model.zip")
        val temporary = File(context.filesDir, "$MODEL_NAME.tmp")
        temporary.deleteRecursively()
        archive.delete()

        try {
            downloadAndVerify(archive)
            extractSafely(archive, temporary)
            if (!isValidModel(temporary)) {
                throw IOException("El modelo descargado está incompleto.")
            }
            if (target.exists() && !target.deleteRecursively()) {
                throw IOException("No se pudo reemplazar el modelo anterior.")
            }
            if (!temporary.renameTo(target)) {
                throw IOException("No se pudo instalar el modelo.")
            }
            return target
        } finally {
            archive.delete()
            temporary.deleteRecursively()
        }
    }

    private fun downloadAndVerify(destination: File) {
        val connection = (URL(MODEL_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 120_000
            requestMethod = "GET"
            instanceFollowRedirects = true
            useCaches = false
        }
        try {
            connection.connect()
            if (connection.responseCode !in 200..299) {
                throw IOException("No se pudo descargar el modelo (HTTP ${connection.responseCode}).")
            }
            val declaredLength = connection.contentLengthLong
            if (declaredLength > MAX_ARCHIVE_BYTES) {
                throw IOException("El archivo del modelo supera el tamaño permitido.")
            }
            connection.inputStream.use { input ->
                FileOutputStream(destination).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var total = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > MAX_ARCHIVE_BYTES) {
                            throw IOException("La descarga del modelo es demasiado grande.")
                        }
                        output.write(buffer, 0, count)
                    }
                    output.fd.sync()
                }
            }
        } finally {
            connection.disconnect()
        }

        val actualHash = sha256(destination)
        if (!actualHash.equals(EXPECTED_SHA256, ignoreCase = true)) {
            destination.delete()
            throw IOException("La verificación del modelo falló. No se instalará.")
        }
    }

    private fun extractSafely(archive: File, destination: File) {
        val root = destination.canonicalFile
        var extractedBytes = 0L
        ZipInputStream(BufferedInputStream(FileInputStream(archive))).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val normalized = entry.name.replace('\\', '/')
                if (normalized.startsWith("/") || normalized.split('/').any { it == ".." }) {
                    throw IOException("El archivo del modelo contiene una ruta no válida.")
                }
                val prefix = "$MODEL_NAME/"
                if (!normalized.startsWith(prefix)) {
                    zip.closeEntry()
                    continue
                }
                val relative = normalized.removePrefix(prefix)
                if (relative.isBlank()) {
                    zip.closeEntry()
                    continue
                }
                val outputFile = File(destination, relative).canonicalFile
                if (!outputFile.path.startsWith(root.path + File.separator)) {
                    throw IOException("Ruta de extracción no válida.")
                }
                if (entry.isDirectory) {
                    outputFile.mkdirs()
                } else {
                    outputFile.parentFile?.mkdirs()
                    FileOutputStream(outputFile).use { output ->
                        zip.copyTo(output)
                        output.fd.sync()
                    }
                }
                zip.closeEntry()
            }
        }
    }

    private fun isValidModel(directory: File): Boolean {
        return directory.isDirectory &&
            File(directory, "am/final.mdl").isFile &&
            File(directory, "conf/model.conf").isFile &&
            File(directory, "graph/words.txt").isFile
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
