package com.ramrah.optimizer

import android.content.Context
import java.io.File

object Maintenance {
    data class Result(
        val freedBytes: Long,
        val deletedFiles: Int,
        val failedFiles: Int,
        val elapsedMs: Long
    )

    /** Deletes only this app's disposable cache directories; never app data or other apps. */
    fun cleanOwnCaches(context: Context): Result {
        val started = System.currentTimeMillis()
        var freed = 0L
        var deleted = 0
        var failed = 0
        val roots = listOfNotNull(
            context.cacheDir,
            context.codeCacheDir,
            context.externalCacheDir
        ).distinctBy { it.absolutePath }

        roots.forEach { root ->
            root.listFiles()?.forEach { child ->
                val outcome = deleteContents(child)
                freed += outcome.freed
                deleted += outcome.deleted
                failed += outcome.failed
            }
        }
        return Result(freed, deleted, failed, System.currentTimeMillis() - started)
    }

    private data class DeleteOutcome(var freed: Long = 0, var deleted: Int = 0, var failed: Int = 0)

    private fun deleteContents(file: File): DeleteOutcome {
        val result = DeleteOutcome()
        if (file.isDirectory) {
            file.listFiles()?.forEach { child ->
                val childResult = deleteContents(child)
                result.freed += childResult.freed
                result.deleted += childResult.deleted
                result.failed += childResult.failed
            }
            if (!file.delete() && file.exists()) result.failed++
        } else if (file.exists()) {
            val size = file.length()
            if (file.delete()) {
                result.freed += size
                result.deleted++
            } else {
                result.failed++
            }
        }
        return result
    }

    /** Only reduces this process's retained samples. It is not a fake whole-device RAM boost. */
    fun trimOwnProcess() {
        MonitorRepository.compactHistory()
    }
}
