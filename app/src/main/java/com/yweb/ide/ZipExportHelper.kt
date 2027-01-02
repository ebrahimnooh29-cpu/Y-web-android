package com.yweb.ide

import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object ZipExportHelper {

    private val sensitiveNames = setOf(
        ".env", ".git", ".git-credentials", ".yweb_trash", ".yweb_backups", ".yweb_ws_id", ".yweb_guide_ver", ".backups", ".DS_Store", "Thumbs.db", "id_rsa"
    )
    private val sensitiveExtensions = setOf("key", "pem", "p12", "jks", "keystore", "tmp", "bak", "log")

    fun findSensitiveOrHiddenFiles(projectDir: File): List<String> {
        val flagged = ArrayList<String>()
        val rootPath = projectDir.canonicalPath
        scan(projectDir, rootPath, flagged)
        return flagged.sorted()
    }

    private fun scan(dir: File, rootPath: String, flagged: MutableList<String>) {
        val children = dir.listFiles() ?: return
        for (child in children) {
            val rel = child.canonicalPath.removePrefix(rootPath).trimStart('/', '\\').replace('\\', '/')
            val lowName = child.name.lowercase()
            val isSensitive = child.name.startsWith(".") ||
                lowName in sensitiveNames ||
                child.extension.lowercase() in sensitiveExtensions ||
                lowName.contains("secret") ||
                lowName.contains("token") ||
                lowName.contains("password") ||
                lowName.contains("credential")
            if (isSensitive) {
                flagged.add(rel)
            } else if (child.isDirectory) {
                scan(child, rootPath, flagged)
            }
        }
    }

    fun exportProjectZip(projectDir: File, outputZip: File, excludeSensitive: Boolean): Int {
        var count = 0
        val rootPath = projectDir.canonicalPath
        ZipOutputStream(FileOutputStream(outputZip)).use { zos ->
            count = zipRecursive(projectDir, rootPath, zos, excludeSensitive)
        }
        return count
    }

    private fun zipRecursive(dir: File, rootPath: String, zos: ZipOutputStream, excludeSensitive: Boolean): Int {
        var added = 0
        val children = dir.listFiles() ?: return 0
        for (child in children) {
            val lowName = child.name.lowercase()
            val isSensitive = child.name.startsWith(".") ||
                lowName in sensitiveNames ||
                child.extension.lowercase() in sensitiveExtensions ||
                lowName.contains("secret") ||
                lowName.contains("token") ||
                lowName.contains("password") ||
                lowName.contains("credential")
            if (excludeSensitive && isSensitive) continue

            if (child.isDirectory) {
                added += zipRecursive(child, rootPath, zos, excludeSensitive)
            } else {
                val rel = child.canonicalPath.removePrefix(rootPath).trimStart('/', '\\').replace('\\', '/')
                zos.putNextEntry(ZipEntry(rel))
                BufferedInputStream(FileInputStream(child)).use { it.copyTo(zos) }
                zos.closeEntry()
                added++
            }
        }
        return added
    }
}
