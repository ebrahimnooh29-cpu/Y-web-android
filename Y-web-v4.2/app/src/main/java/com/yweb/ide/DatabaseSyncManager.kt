package com.yweb.ide

import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class DbSyncResult(
    val copiedCount: Int,
    val backedUpCount: Int,
    val skippedCount: Int
)

class DatabaseSyncManager {

    private val dbExtensions = setOf("db", "sqlite", "sqlite3", "sql")
    private val ignoredDirs = setOf(".git", ".yweb_trash", ".yweb_backups", ".backups", "database")
    @Volatile
    private var lastAutoSyncAtMs: Long = 0L

    fun sharedDatabaseDir(workspaceBaseDir: File): File {
        return File(workspaceBaseDir, "database").apply { mkdirs() }
    }

    fun ensureDatabaseDir(workspaceBaseDir: File): File {
        val dbDir = sharedDatabaseDir(workspaceBaseDir)
        File(dbDir, ".backups").mkdirs()
        val readme = File(dbDir, "README_DATABASE.txt")
        if (!readme.exists()) {
            try {
                readme.writeText(
                    "مجلد قواعد البيانات المشترك في Y-web (YwebWorkspace/database)\n" +
                        "- ضع هنا ملفات: .sql, .sqlite, .sqlite3, .db\n" +
                        "- أي ملف قاعدة بيانات تحفظه داخل مشاريعك يُنسخ تلقائياً إلى هذا المجلد (إن كان أحدث وغير فارغ).\n" +
                        "- يحتفظ التطبيق بنسخة احتياطية داخل .backups قبل استبدال أي ملف قديم.\n" +
                        "- للمزامنة مع Termux: تأكد من صلاحية RUN_COMMAND وتفعيل allow-external-apps = true.\n"
                )
            } catch (_: Exception) {
            }
        }
        return dbDir
    }

    fun isDatabaseFile(file: File): Boolean {
        return file.isFile && file.extension.lowercase(Locale.ROOT) in dbExtensions
    }

    fun listDatabaseFiles(workspaceBaseDir: File): List<File> {
        val dir = ensureDatabaseDir(workspaceBaseDir)
        return dir.listFiles()
            ?.filter { isDatabaseFile(it) }
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()
    }

    fun syncProjectToCentralDb(projectRoot: File, workspaceBaseDir: File): DbSyncResult {
        val dbDir = ensureDatabaseDir(workspaceBaseDir)
        val dbDirCanonical = try { dbDir.canonicalPath } catch (_: Exception) { dbDir.absolutePath }
        val projCanonical = try { projectRoot.canonicalPath } catch (_: Exception) { projectRoot.absolutePath }

        if (projCanonical == dbDirCanonical || projCanonical.startsWith(dbDirCanonical + File.separator)) {
            return DbSyncResult(0, 0, 0)
        }

        val backupsDir = File(dbDir, ".backups").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        var copied = 0
        var backedUp = 0
        var skipped = 0

        val candidates = mutableListOf<File>()
        collectProjectDbFiles(projectRoot, 0, candidates)

        for (src in candidates) {
            if (!src.exists() || src.length() == 0L) {
                skipped++
                continue
            }
            val dest = File(dbDir, src.name)
            val srcCanon = try { src.canonicalPath } catch (_: Exception) { src.absolutePath }
            val destCanon = try { dest.canonicalPath } catch (_: Exception) { dest.absolutePath }
            if (srcCanon == destCanon) continue

            try {
                if (dest.exists()) {
                    val sameSize = dest.length() == src.length()
                    val srcIsNewer = src.lastModified() > dest.lastModified()
                    if (!srcIsNewer && sameSize) {
                        skipped++
                        continue
                    }
                    if (!srcIsNewer && dest.length() > 0L) {
                        skipped++
                        continue
                    }
                    if (dest.length() > 0L) {
                        val bFile = File(backupsDir, "${dest.nameWithoutExtension}_${stamp}.${dest.extension}")
                        dest.copyTo(bFile, overwrite = true)
                        backedUp++
                    }
                }
                src.copyTo(dest, overwrite = true)
                dest.setLastModified(src.lastModified())
                copied++
            } catch (_: Exception) {
                skipped++
            }
        }

        return DbSyncResult(copied, backedUp, skipped)
    }

    fun copyDbFileToProject(dbFile: File, projectRoot: File): File {
        val dest = File(projectRoot, dbFile.name)
        if (dest.exists() && dest.length() > 0L) {
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val projBackupDir = File(projectRoot, ".yweb_backups").apply { mkdirs() }
            dest.copyTo(File(projBackupDir, "${dest.nameWithoutExtension}_${stamp}.${dest.extension}"), overwrite = true)
        }
        dbFile.copyTo(dest, overwrite = true)
        return dest
    }

    fun shouldTriggerAutoSync(cooldownMs: Long = 15_000L): Boolean {
        val now = System.currentTimeMillis()
        if (now - lastAutoSyncAtMs < cooldownMs) return false
        lastAutoSyncAtMs = now
        return true
    }

    fun buildTermuxSyncCommand(
        workspaceBaseDir: File,
        importSqlFile: File? = null,
        dumpMariaDb: Boolean = true,
        interactivePause: Boolean = false
    ): String {
        val dbPath = ensureDatabaseDir(workspaceBaseDir).absolutePath
        val qDbPath = escapeShell(dbPath)
        val qImport = importSqlFile?.let { escapeShell(it.absolutePath) }
        val sanitizedDbName = importSqlFile?.nameWithoutExtension
            ?.replace(Regex("[^A-Za-z0-9_]"), "_")
            ?.let { if (it.isBlank()) "yweb_db" else if (it[0].isDigit()) "db_$it" else it }

        return buildString {
            append("DB_DIR=$qDbPath; ")
            append("BACKUP_DIR=\"\$HOME/yweb_db_backups\"; ")
            append("mkdir -p \"\$DB_DIR\" \"\$DB_DIR/.backups\" \"\$BACKUP_DIR\"; ")
            append("for f in \"\$DB_DIR\"/*.sql \"\$DB_DIR\"/*.sqlite \"\$DB_DIR\"/*.sqlite3 \"\$DB_DIR\"/*.db; do ")
            append("[ -f \"\$f\" ] && [ -s \"\$f\" ] && cp -u \"\$f\" \"\$BACKUP_DIR/\"; ")
            append("done; ")
            append("for f in \"\$BACKUP_DIR\"/*.sqlite \"\$BACKUP_DIR\"/*.sqlite3 \"\$BACKUP_DIR\"/*.db; do ")
            append("[ -f \"\$f\" ] && [ -s \"\$f\" ] && cp -u \"\$f\" \"\$DB_DIR/\"; ")
            append("done; ")
            if (dumpMariaDb) {
                append("if command -v mariadb-admin >/dev/null 2>&1 && mariadb-admin -h 127.0.0.1 -P 3306 -u root ping >/dev/null 2>&1; then ")
                append("STAMP=\$(date +%Y%m%d_%H%M%S); ")
                append("DBS=\$(mariadb -h 127.0.0.1 -P 3306 -u root -N -e \"SHOW DATABASES;\" 2>/dev/null | grep -Ev '^(information_schema|performance_schema|mysql|sys)\$' || true); ")
                append("for db in \$DBS; do ")
                append("DUMP=\"\$BACKUP_DIR/\${db}_\${STAMP}.sql\"; ")
                append("if mariadb-dump -h 127.0.0.1 -P 3306 -u root --single-transaction --routines --triggers --databases \"\$db\" > \"\$DUMP\" 2>/dev/null && [ -s \"\$DUMP\" ]; then ")
                append("[ -f \"\$DB_DIR/\${db}.sql\" ] && [ -s \"\$DB_DIR/\${db}.sql\" ] && cp -f \"\$DB_DIR/\${db}.sql\" \"\$DB_DIR/.backups/\${db}_\${STAMP}_prev.sql\"; ")
                append("cp -f \"\$DUMP\" \"\$DB_DIR/\${db}.sql\"; ")
                append("echo \"Exported DB: \$db -> \$DB_DIR/\${db}.sql\"; ")
                append("fi; ")
                append("done; ")
                append("fi; ")
            }
            if (qImport != null && sanitizedDbName != null) {
                val qTargetDb = escapeShell(sanitizedDbName)
                append("SQL_FILE=$qImport; ")
                append("if ! mariadb-admin -h 127.0.0.1 -P 3306 -u root ping >/dev/null 2>&1; then ")
                append("mariadbd-safe --datadir=\"\$PREFIX/var/lib/mysql\" >/dev/null 2>&1 & sleep 2; ")
                append("fi; ")
                append("if grep -iqE 'CREATE[[:space:]]+DATABASE|^[[:space:]]*USE[[:space:]]+' \"\$SQL_FILE\"; then ")
                append("mariadb -h 127.0.0.1 -P 3306 -u root < \"\$SQL_FILE\" && echo \"Imported: \$SQL_FILE\"; ")
                append("else ")
                append("mariadb -h 127.0.0.1 -P 3306 -u root -e \"CREATE DATABASE IF NOT EXISTS $sanitizedDbName CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;\" && ")
                append("mariadb -h 127.0.0.1 -P 3306 -u root $qTargetDb < \"\$SQL_FILE\" && echo \"Imported into $sanitizedDbName: \$SQL_FILE\"; ")
                append("fi; ")
            }
            append("echo \"Y-web DB sync finished: \$DB_DIR\"")
            if (interactivePause) {
                append("; read -n 1 -s -r -p 'اضغط أي مفتاح للإغلاق'")
            }
        }
    }

    private fun collectProjectDbFiles(dir: File, depth: Int, out: MutableList<File>) {
        if (depth > 3 || !dir.isDirectory) return
        val children = dir.listFiles() ?: return
        for (c in children) {
            if (c.isDirectory) {
                if (c.name in ignoredDirs) continue
                collectProjectDbFiles(c, depth + 1, out)
            } else if (isDatabaseFile(c)) {
                out.add(c)
            }
        }
    }

    private fun escapeShell(value: String): String = "'" + value.replace("'", "'\"'\"'") + "'"
}
