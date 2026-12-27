package com.example.util

import java.io.File
import java.io.FileOutputStream

/** Keeps a durable copy of the database, SQLite sidecars, and database-key prefs until restore commits. */
internal object RestoreFileTransaction {
    private const val JOURNAL = "pending"

    fun begin(databaseFile: File, keyPrefsFile: File, directory: File) {
        recover(databaseFile, keyPrefsFile, directory)
        check(directory.deleteRecursively() || !directory.exists())
        check(directory.mkdirs() || directory.isDirectory)
        val targets = targets(databaseFile, keyPrefsFile)
        try {
            val existing = targets.filter { (name, file) ->
                if (!file.exists()) false else {
                    copySynced(file, File(directory, name))
                    true
                }
            }.keys
            val stagedJournal = File(directory, "pending.tmp")
            FileOutputStream(stagedJournal).use { out ->
                out.write(existing.joinToString("\n").toByteArray(Charsets.UTF_8))
                out.fd.sync()
            }
            moveAtomically(stagedJournal, File(directory, JOURNAL))
        } catch (e: Exception) {
            directory.deleteRecursively()
            throw e
        }
    }

    fun recover(databaseFile: File, keyPrefsFile: File, directory: File) {
        val journal = File(directory, JOURNAL)
        if (!journal.exists()) {
            directory.deleteRecursively()
            return
        }
        val existing = journal.readLines().toSet()
        targets(databaseFile, keyPrefsFile).forEach { (name, target) ->
            if (name in existing) {
                val backup = File(directory, name)
                check(backup.isFile) { "Salinan pemulihan ${backup.name} tidak ditemukan." }
                val staged = File(target.path + ".restore-recovery")
                copySynced(backup, staged)
                moveAtomically(staged, target)
            } else {
                check(!target.exists() || target.delete())
            }
        }
        check(journal.delete())
        directory.deleteRecursively()
    }

    fun commit(directory: File) {
        val journal = File(directory, JOURNAL)
        check(!journal.exists() || journal.delete())
        directory.deleteRecursively()
    }

    private fun targets(databaseFile: File, keyPrefsFile: File) = linkedMapOf(
        "database" to databaseFile,
        "database-journal" to File(databaseFile.path + "-journal"),
        "database-wal" to File(databaseFile.path + "-wal"),
        "database-shm" to File(databaseFile.path + "-shm"),
        "key-prefs" to keyPrefsFile
    )

    fun moveAtomically(from: File, to: File) {
        java.nio.file.Files.move(from.toPath(), to.toPath(),
            java.nio.file.StandardCopyOption.ATOMIC_MOVE,
            java.nio.file.StandardCopyOption.REPLACE_EXISTING
        )
    }

    private fun copySynced(source: File, target: File) {
        target.parentFile?.let { check(it.mkdirs() || it.isDirectory) }
        FileOutputStream(target).use { output ->
            source.inputStream().use { it.copyTo(output) }
            output.fd.sync()
        }
    }
}
