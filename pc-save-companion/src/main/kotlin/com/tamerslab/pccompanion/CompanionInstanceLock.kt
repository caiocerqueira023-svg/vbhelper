package com.tamerslab.pccompanion

import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption

/**
 * One companion per state directory. A second double-click exits with a readable message instead of
 * exposing the same saves twice or fighting over the HTTPS port.
 */
object CompanionInstanceLock {
    fun acquire(directory: Path): AutoCloseable? {
        Files.createDirectories(directory)
        val channel = try {
            FileChannel.open(directory.resolve("companion.lock"),
                StandardOpenOption.CREATE, StandardOpenOption.WRITE)
        } catch (_: Exception) {
            // Windows denies opening a lock file that another companion still owns.
            return null
        }
        val lock: FileLock? = try {
            channel.tryLock()
        } catch (_: OverlappingFileLockException) {
            null
        } catch (_: Exception) {
            null
        }
        if (lock == null) {
            runCatching { channel.close() }
            return null
        }
        return AutoCloseable {
            runCatching { lock.release() }
            runCatching { channel.close() }
        }
    }
}
