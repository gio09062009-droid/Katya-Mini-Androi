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
    private const val MAX_EXTRACTED_BYTES = 180L * 1024L * 1024L

    @Throws(IOException::class)
    fun ensureInstalled(context: Context): File {
        val target = File(context.filesDir, MODEL_NAME)
        if (isValidModel(target)) return target

        // Keep the archive out of cacheDir: Android may evict cache files while
        // the download/extraction is running.
        val archive = File(context.filesDir, "$MODEL_NAME.zip")
        val partial = File(context.filesDir, "$MODEL_NAME.zip.part")
        val temporary = File(context.filesDir, "$MODEL_NAME.tmp")
        temporary.deleteRecursively()
        partial.delete()
        archive.delete()

        try {
            downloadAndVerify(partial)
            if (!partial.isFile || partial.length() <= 0L) {
                throw IOException("La descarga terminó, pero el archivo ZIP no existe o está vacío.")
            }
            if (!partial.renameTo(archive)) {
                throw IOException("La descarga terminó, pero no se pudo guardar el ZIP del modelo.")
            }
            if (!archive.isFile || archive.length() <= 0L) {
                throw IOException("No se encontró el ZIP del modelo después de guardarlo.")
            }

            extractSafely(archive, temporary)
            if (!isValidModel(temporary)) {
                throw IOException("El ZIP se descargó, pero su contenido no está completo.")
            }
            if (target.exists() && !target.deleteRecursively()) {
                throw IOException("No se pudo reemplazar el modelo anterior.")
            }
            if (!temporary.renameTo(target)) {
                throw IOException("No se pudo instalar el modelo.")
            }
            return target
        } finally {
            partial.delete()
            archive.delete()
            temporary.deleteRecursively()
        }
    }

    private fun downloadAndVerify(destination: File) {
        val connection = (URL(MODEL_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 30_000
            readTimeout = 180_000
            requestMethod = "GET"
            instanceFollowRedirects = true
            useCaches = false
        }
        try {
            connection.connect()
            val response = connection.responseCode
            if (response !in 200..299) {
                throw IOException("No se pudo descargar el modelo (HTTP $response).")
            }
            val declaredLength = connection.contentLengthLong
            if (declaredLength == 0L) {
                throw IOException("El servidor respondió con un archivo vacío.")
            }
            if (declaredLength > MAX_ARCHIVE_BYTES) {
                throw IOException("El archivo del modelo supera el tamaño permitido.")
            }
            connection.inputStream.use { input ->
                FileOutputStream(destination, false).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var total = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        if (count == 0) continue
                        total += count
                        if (total > MAX_ARCHIVE_BYTES) {
                            throw IOException("La descarga del modelo supera el tamaño permitido.")
                        }
                        output.write(buffer, 0, count)
                    }
                    output.fd.sync()
                    if (total == 0L) {
                        throw IOException("El servidor no entregó datos para el modelo.")
                    }
                }
            }
        } finally {
            connection.disconnect()
        }

        if (!destination.isFile || destination.length() <= 0L) {
            throw IOException("No se creó el archivo descargado del modelo.")
        }
        val actualHash = sha256(destination)
        if (!actualHash.equals(EXPECTED_SHA256, ignoreCase = true)) {
            destination.delete()
            throw IOException("La descarga llegó incompleta o dañada (SHA-256 incorrecto).")
        }
    }

    private fun extractSafely(archive: File, destination: File) {
        if (!archive.isFile || archive.length() <= 0L) {
            throw IOException("No se puede extraer: el ZIP del modelo no existe.")
        }
        if (!destination.exists() && !destination.mkdirs()) {
            throw IOException("No se pudo crear la carpeta temporal del modelo.")
        }
        val root = destination.canonicalFile
        var extractedBytes = 0L
        ZipInputStream(BufferedInputStream(FileInputStream(archive))).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val normalized = entry.name.replace('\\\\', '/')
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
                    if (!outputFile.exists() && !outputFile.mkdirs()) {
                        throw IOException("No se pudo crear una carpeta del modelo.")
                    }
                } else {
                    outputFile.parentFile?.let { parent ->
                        if (!parent.exists() && !parent.mkdirs()) {
                            throw IOException("No se pudo crear una carpeta del modelo.")
                        }
                    }
                    FileOutputStream(outputFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val count = zip.read(buffer)
                            if (count < 0) break
                            if (count == 0) continue
                            extractedBytes += count
                            if (extractedBytes > MAX_EXTRACTED_BYTES) {
                                throw IOException("El contenido extraído supera el tamaño permitido.")
                            }
                            output.write(buffer, 0, count)
                        }
                        output.fd.sync()
                    }
                }
                zip.closeEntry()
            }
        }
    }

    private fun isValidModel(directory: File): Boolean {
        // This Vosk small Spanish model uses Gr.fst + HCLr.fst and
        // word_boundary.int; it does NOT contain graph/words.txt.
        return directory.isDirectory &&
            File(directory, "am/final.mdl").isFile &&
            File(directory, "conf/model.conf").isFile &&
            File(directory, "conf/mfcc.conf").isFile &&
            File(directory, "graph/Gr.fst").isFile &&
            File(directory, "graph/HCLr.fst").isFile &&
            File(directory, "graph/phones/word_boundary.int").isFile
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
