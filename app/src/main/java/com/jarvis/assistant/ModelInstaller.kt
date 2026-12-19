package com.jarvis.assistant

import android.content.Context
import android.content.res.AssetManager
import java.io.File

/** Menyalin model Vosk dari assets ke penyimpanan app (sekali saja) karena Vosk butuh jalur folder biasa. */
object ModelInstaller {
    private const val ASSET_DIR = "model-en"

    /** Mengembalikan jalur folder model. Melempar exception jika model tidak ada di assets. */
    fun install(c: Context): String {
        val target = File(c.filesDir, "vosk-model")
        val marker = File(target, ".done")
        if (marker.exists()) return target.absolutePath

        target.deleteRecursively()
        target.mkdirs()
        copy(c.assets, ASSET_DIR, target)
        marker.writeText("ok")
        return target.absolutePath
    }

    private fun copy(am: AssetManager, assetPath: String, dest: File) {
        val names = am.list(assetPath) ?: emptyArray()
        if (names.isEmpty()) {
            // File biasa. Jika ternyata tidak ada, open() melempar FileNotFoundException.
            am.open(assetPath).use { input ->
                dest.outputStream().use { out -> input.copyTo(out) }
            }
            return
        }
        dest.mkdirs()
        for (n in names) copy(am, "$assetPath/$n", File(dest, n))
    }
}
