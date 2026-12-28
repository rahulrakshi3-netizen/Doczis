package com.doczis.app.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import java.io.File
import java.io.FileOutputStream

/**
 * Helpers for keeping files that were opened through the system picker usable
 * after the app restarts.
 *
 * A picker only hands the app a short-lived read grant. That grant is gone the
 * next time the app launches, so replaying the stored `content://` URI used to
 * crash the viewer with a SecurityException. Every external document that is
 * opened is therefore copied once into app-private storage and that stable
 * path is what gets recorded in Room.
 */
object DocumentAccess {

    private const val VIEWED_DIR = "viewed"
    private const val MAX_COPY_BYTES = 64L * 1024 * 1024

    /** Asks the provider to keep the read grant for future launches, when supported. */
    fun persistReadPermission(context: Context, uri: Uri) {
        if (uri.scheme != "content") return
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
    }

    /** True when this app can still open the given URI right now. */
    fun canRead(context: Context, uri: Uri): Boolean {
        return when (uri.scheme) {
            "file" -> uri.path?.let { path ->
                val file = File(path)
                file.exists() && file.canRead()
            } ?: false

            "content" -> runCatching {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { true } ?: false
            }.getOrDefault(false)

            else -> false
        }
    }

    /**
     * Returns a path that stays readable after a restart.
     *
     * Files that already live in app storage are returned as-is. External
     * content is copied into `filesDir/viewed/`, keyed by [fileName].
     */
    fun readablePathFor(context: Context, uri: Uri, fileName: String): String? {
        return when (uri.scheme) {
            "file" -> uri.path

            "content" -> {
                if (uri.authority == "${context.packageName}.fileprovider") {
                    // Already ours, so the URI is stable across launches.
                    return uri.toString()
                }
                if (!canRead(context, uri)) return null
                copyToViewed(context, uri, fileName)?.absolutePath
            }

            else -> null
        }
    }

    private fun copyToViewed(context: Context, uri: Uri, fileName: String): File? {
        val dir = File(context.filesDir, VIEWED_DIR)
        if (!dir.exists() && !dir.mkdirs()) return null

        val safeName = fileName
            .replace(Regex("[^A-Za-z0-9._ -]"), "_")
            .trim()
            .ifBlank { "document" }
        val dest = File(dir, safeName)

        return runCatching {
            val input = context.contentResolver.openInputStream(uri) ?: return null
            input.use { stream ->
                FileOutputStream(dest).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val read = stream.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > MAX_COPY_BYTES) {
                            dest.delete()
                            return null
                        }
                        output.write(buffer, 0, read)
                    }
                }
            }
            if (dest.length() == 0L) {
                dest.delete()
                return null
            }
            dest
        }.getOrNull()
    }
}
