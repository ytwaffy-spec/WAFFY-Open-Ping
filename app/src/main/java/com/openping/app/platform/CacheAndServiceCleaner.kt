package com.openping.app.platform

import android.content.Context
import java.io.File

/**
 * Performs ONLY legitimate, self-scoped cleanup:
 * - Clears OpenPing's own temporary cache directories.
 * - Reports exact bytes cleared.
 * Never claims to clear other apps' caches or force-stop third-party apps.
 */
class CacheAndServiceCleaner(private val context: Context) {

    fun clearOpenPingCache(): Long {
        var bytesCleared = 0L
        listOf(context.cacheDir, context.codeCacheDir).forEach { dir ->
            bytesCleared += deleteContents(dir)
        }
        return bytesCleared
    }

    private fun deleteContents(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        var freed = 0L
        dir.listFiles()?.forEach { file ->
            freed += if (file.isDirectory) {
                val inner = deleteContents(file)
                file.delete()
                inner
            } else {
                val size = file.length()
                if (file.delete()) size else 0L
            }
        }
        return freed
    }
}
