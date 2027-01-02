package com.yweb.ide

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipInputStream

enum class SyncEngineMode { AUTO, TERMUX, API }

data class ParsedGitHubUrl(
    val owner: String,
    val repo: String,
    val branch: String? = null
) {
    val slug: String get() = "$owner/$repo"
    val httpsUrl: String get() = "https://github.com/$owner/$repo.git"
}

data class FolderRepoBinding(
    val folderPath: String,
    val repoSlug: String,
    val branch: String,
    val mode: SyncEngineMode = SyncEngineMode.AUTO
)

data class RepoInspectResult(
    val hasDotGit: Boolean,
    val localOriginSlug: String?,
    val savedBinding: FolderRepoBinding?,
    val originMismatch: Boolean,
    val termuxInstalled: Boolean
)

data class SyncOutcome(
    val success: Boolean,
    val engineUsed: String,
    val message: String,
    val backupDir: File? = null
)

class GitSyncManager(
    private val context: Context,
    private val prefs: SharedPreferences
) {
    @Volatile
    var isSyncLocked: Boolean = false
        private set

    fun getToken(): String = prefs.getString(KEY_GH_PAT, "")?.trim().orEmpty()

    fun saveToken(token: String) {
        prefs.edit().putString(KEY_GH_PAT, token.trim()).apply()
    }

    fun getBinding(folder: File): FolderRepoBinding? {
        val raw = prefs.getString(bindingKey(folder), null) ?: return null
        return try {
            val obj = JSONObject(raw)
            val modeName = obj.optString("mode", "AUTO")
            FolderRepoBinding(
                folderPath = folder.absolutePath,
                repoSlug = obj.optString("slug", ""),
                branch = obj.optString("branch", "main").ifBlank { "main" },
                mode = SyncEngineMode.values().firstOrNull { it.name == modeName } ?: SyncEngineMode.AUTO
            )
        } catch (_: Exception) {
            null
        }
    }

    fun saveBinding(binding: FolderRepoBinding) {
        val obj = JSONObject().apply {
            put("slug", binding.repoSlug)
            put("branch", binding.branch.ifBlank { "main" })
            put("mode", binding.mode.name)
        }
        prefs.edit().putString(bindingKey(File(binding.folderPath)), obj.toString()).apply()
    }

    fun parseGitHubUrl(rawInput: String): ParsedGitHubUrl? {
        val raw = rawInput.trim()
        if (raw.isEmpty()) return null

        val sanitized = raw.replace(Regex("https?://[^@\\s]+@github\\.com"), "https://github.com")

        val sshRegex = Regex("^git@github\\.com:([^/\\s]+)/([^/\\s.]+?)(?:\\.git)?$", RegexOption.IGNORE_CASE)
        sshRegex.find(sanitized)?.let { m ->
            return ParsedGitHubUrl(m.groupValues[1], m.groupValues[2], null)
        }

        val httpsRegex = Regex(
            "github\\.com/([^/\\s]+)/([^/\\s?#]+?)(?:\\.git)?(?:/tree/([^/?#\\s]+))?(?:[/?#].*)?$",
            RegexOption.IGNORE_CASE
        )
        httpsRegex.find(sanitized)?.let { m ->
            val owner = m.groupValues[1]
            val repo = m.groupValues[2].removeSuffix(".git")
            val branch = m.groupValues[3].takeIf { it.isNotBlank() }
            return ParsedGitHubUrl(owner, repo, branch)
        }

        val slugRegex = Regex("^([A-Za-z0-9_.-]+)/([A-Za-z0-9_.-]+)$")
        slugRegex.find(sanitized.removeSuffix(".git"))?.let { m ->
            return ParsedGitHubUrl(m.groupValues[1], m.groupValues[2], null)
        }

        return null
    }

    fun detectLocalOriginSlug(folder: File): String? {
        val configFile = File(folder, ".git/config")
        if (!configFile.exists() || !configFile.isFile) return null
        return try {
            val lines = configFile.readLines()
            var inOrigin = false
            for (line in lines) {
                val t = line.trim()
                if (t.startsWith("[")) {
                    inOrigin = t.equals("[remote \"origin\"]", ignoreCase = true)
                } else if (inOrigin && t.startsWith("url", ignoreCase = true)) {
                    val urlVal = t.substringAfter("=", "").trim()
                    return parseGitHubUrl(urlVal)?.slug
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    fun isTermuxInstalled(): Boolean {
        return try {
            context.packageManager.getPackageInfo("com.termux", 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    fun inspectFolder(folder: File): RepoInspectResult {
        val hasDotGit = File(folder, ".git").exists()
        val localSlug = detectLocalOriginSlug(folder)
        val saved = getBinding(folder)
        val mismatch = !localSlug.isNullOrBlank() &&
            saved != null &&
            saved.repoSlug.isNotBlank() &&
            !localSlug.equals(saved.repoSlug, ignoreCase = true)
        return RepoInspectResult(
            hasDotGit = hasDotGit,
            localOriginSlug = localSlug,
            savedBinding = saved,
            originMismatch = mismatch,
            termuxInstalled = isTermuxInstalled()
        )
    }

    fun createLocalBackup(folder: File): File? {
        return try {
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val backupRoot = File(folder, ".yweb_backups/$stamp")
            backupRoot.mkdirs()
            val files = folder.listFiles().orEmpty()
            for (f in files) {
                if (f.name == ".git" || f.name == ".yweb_backups" || f.name == ".backups" || f.name == ".yweb_trash" || f.name == ".yweb_ws_id" || f.name == ".git-credentials" || f.name == "keystore.properties" || f.name.endsWith(".jks") || f.name.endsWith(".keystore")) continue
                copyRecursivelySafe(f, File(backupRoot, f.name))
            }
            backupRoot
        } catch (_: Exception) {
            null
        }
    }

    fun buildQuickDiffSummary(folder: File, maxFiles: Int = 40): String {
        val list = mutableListOf<File>()
        collectTextFiles(folder, folder, list, maxFiles)
        val totalBytes = list.sumOf { it.length() }
        return "عدد الملفات الجاهزة للمزامنة: ${list.size} ملف (الحجم التقريبي: ${totalBytes / 1024} KB)\n" +
            list.take(8).joinToString("\n") { "• " + it.relativeTo(folder).path } +
            if (list.size > 8) "\n... (+${list.size - 8} ملفات أخرى)" else ""
    }

    fun extractZipIntoFolder(zipFile: File, targetFolder: File): Int {
        var count = 0
        val canonicalTarget = targetFolder.canonicalPath
        ZipInputStream(BufferedInputStream(FileInputStream(zipFile))).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val outFile = File(targetFolder, entry.name)
                if (!outFile.canonicalPath.startsWith(canonicalTarget + File.separator) && outFile.canonicalPath != canonicalTarget) {
                    throw SecurityException("تم رفض مسار غير آمن داخل الأرشيف: ${entry.name}")
                }
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    FileOutputStream(outFile).use { fos -> zis.copyTo(fos) }
                    count++
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return count
    }

    fun hasTermuxRunPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            TERMUX_RUN_PERMISSION
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun runTermuxCommandDetailed(script: String, background: Boolean = false): Pair<Boolean, String> {
        if (!isTermuxInstalled()) return false to "NOT_INSTALLED"
        if (!hasTermuxRunPermission()) return false to "NO_PERMISSION"
        return try {
            val intent = Intent("com.termux.RUN_COMMAND").apply {
                setClassName("com.termux", "com.termux.app.RunCommandService")
                putExtra("com.termux.RUN_COMMAND_PATH", "/data/data/com.termux/files/usr/bin/bash")
                putExtra("com.termux.RUN_COMMAND_ARGUMENTS", arrayOf("-lc", script))
                putExtra("com.termux.RUN_COMMAND_WORKDIR", "/data/data/com.termux/files/home")
                putExtra("com.termux.RUN_COMMAND_BACKGROUND", background)
            }
            context.startService(intent)
            true to "OK"
        } catch (_: SecurityException) {
            false to "NO_PERMISSION"
        } catch (_: Exception) {
            false to "BLOCKED"
        }
    }

    fun runTermuxCommand(script: String, background: Boolean = false): Boolean {
        return runTermuxCommandDetailed(script, background).first
    }

    fun buildPhpServerCommand(projectDir: File, host: String, port: Int, startMariaDb: Boolean = true): String {
        val qPath = escapeShell(projectDir.absolutePath)
        val qBind = escapeShell("$host:$port")
        val qPortMatch = escapeShell(":$port")
        return buildString {
            append("printf 'Y-web Active Project: %s\\n' $qPath; ")
            append("for pid in \$(pgrep -x php 2>/dev/null || true); do ")
            append("if tr '\\0' ' ' < \"/proc/\$pid/cmdline\" 2>/dev/null | grep -qF -- $qPortMatch; then ")
            append("kill \"\$pid\" 2>/dev/null || true; ")
            append("fi; ")
            append("done; sleep 0.3; ")
            if (startMariaDb) {
                append("if command -v mariadbd-safe >/dev/null 2>&1 && ! mariadb-admin -h 127.0.0.1 -P 3306 -u root ping >/dev/null 2>&1; then ")
                append("mariadbd-safe --datadir=\"\$PREFIX/var/lib/mysql\" >/dev/null 2>&1 & sleep 2; ")
                append("fi; ")
            }
            append("php -S $qBind -t $qPath")
        }
    }

    fun safePull(folder: File, binding: FolderRepoBinding): SyncOutcome {
        if (isSyncLocked) return SyncOutcome(false, "LOCKED", "توجد عملية مزامنة جارية حالياً.")
        isSyncLocked = true
        try {
            val backup = createLocalBackup(folder)
            val preferTermux = binding.mode == SyncEngineMode.TERMUX ||
                (binding.mode == SyncEngineMode.AUTO && isTermuxInstalled())

            if (preferTermux) {
                val path = escapeShell(folder.absolutePath)
                val branch = escapeShell(binding.branch)
                val remoteUrl = escapeShell("https://github.com/${binding.repoSlug}.git")
                val cmd = buildString {
                    append("mkdir -p $path && cd $path && ")
                    append("git config --global --add safe.directory $path; ")
                    append("if [ ! -d .git ]; then ")
                    append("git init && git remote add origin $remoteUrl && git fetch origin && git checkout -B $branch origin/$branch 2>/dev/null || true; ")
                    append("else ")
                    append("git fetch origin && git pull --rebase origin $branch; ")
                    append("fi; ")
                    append("echo '--- Y-web Pull Finished ---'; git status -s; read -n 1 -s -r -p 'اضغط أي مفتاح للإغلاق'")
                }
                if (runTermuxCommand(cmd, background = false)) {
                    return SyncOutcome(
                        success = true,
                        engineUsed = "Termux Git",
                        message = "تم إرسال أمر السحب الآمن (pull --rebase) إلى Termux مع نسخة احتياطية في .yweb_backups.",
                        backupDir = backup
                    )
                }
            }

            return pullViaApi(folder, binding, backup)
        } finally {
            isSyncLocked = false
        }
    }

    fun safePush(
        folder: File,
        binding: FolderRepoBinding,
        commitMessage: String,
        singleFile: File? = null,
        zipFile: File? = null,
        extractZipFirst: Boolean = true
    ): SyncOutcome {
        if (isSyncLocked) return SyncOutcome(false, "LOCKED", "توجد عملية مزامنة جارية حالياً.")
        isSyncLocked = true
        try {
            if (zipFile != null && extractZipFirst) {
                extractZipIntoFolder(zipFile, folder)
            }

            val isHeavy = singleFile == null || zipFile != null
            val useTermux = binding.mode == SyncEngineMode.TERMUX ||
                (binding.mode == SyncEngineMode.AUTO && isTermuxInstalled() && (isHeavy || File(folder, ".git").exists()))

            if (useTermux) {
                val path = escapeShell(folder.absolutePath)
                val branch = escapeShell(binding.branch)
                val pushRefspec = escapeShell("refs/heads/${binding.branch}:refs/heads/${binding.branch}")
                val msg = escapeShell(commitMessage.ifBlank { "sync from Y-web" })
                val remoteUrl = escapeShell("https://github.com/${binding.repoSlug}.git")
                val targetAdd = if (singleFile != null) {
                    escapeShell(singleFile.relativeTo(folder).path)
                } else {
                    "."
                }
                val cmd = buildString {
                    append("cd $path && ")
                    append("git config --global --add safe.directory $path; ")
                    append("if [ ! -d .git ]; then git init && git branch -M $branch && git remote add origin $remoteUrl; fi; ")
                    append("for pat in '.yweb_backups/' '.backups/' '.yweb_trash/' '.yweb_ws_id' '.git-credentials' '*.jks' '*.keystore' 'keystore.properties'; do grep -qxF \"\$pat\" .gitignore 2>/dev/null || echo \"\$pat\" >> .gitignore; done; ")
                    append("git add $targetAdd && ")
                    append("git commit -m $msg || echo 'لا توجد تغييرات جديدة للحفظ'; ")
                    append("git fetch origin && git pull --rebase origin $branch && git -c remote.origin.mirror=false push -u origin $pushRefspec; ")
                    append("echo '--- Y-web Push Finished ---'; git status -s; read -n 1 -s -r -p 'اضغط أي مفتاح للإغلاق'")
                }
                if (runTermuxCommand(cmd, background = false)) {
                    return SyncOutcome(
                        success = true,
                        engineUsed = "Termux Git",
                        message = "تم إرسال أمر المزامنة والرفع الآمن إلى Termux (بدون --force لحماية الفريق)."
                    )
                }
            }

            val targetFiles = when {
                singleFile != null -> listOf(singleFile)
                zipFile != null && !extractZipFirst -> listOf(zipFile)
                else -> {
                    val list = mutableListOf<File>()
                    collectTextFiles(folder, folder, list, 25)
                    list
                }
            }
            return pushFilesViaApi(folder, binding, targetFiles, commitMessage.ifBlank { "update from Y-web" })
        } finally {
            isSyncLocked = false
        }
    }

    fun verifyRemoteRepoApi(binding: FolderRepoBinding): SyncOutcome {
        return try {
            val url = URL("https://api.github.com/repos/${binding.repoSlug}")
            val conn = openGitHubConn(url, "GET")
            val code = conn.responseCode
            val body = readStreamSafe(if (code in 200..299) conn.inputStream else conn.errorStream)
            if (code in 200..299) {
                val obj = JSONObject(body)
                val defBranch = obj.optString("default_branch", "main")
                val priv = if (obj.optBoolean("private")) "خاص" else "عام"
                SyncOutcome(true, "GitHub API", "المستودع متصل ($priv) • الفرع الافتراضي: $defBranch")
            } else {
                SyncOutcome(false, "GitHub API", "فشل التحقق (HTTP $code). تأكد من اسم المستودع وصلاحية PAT.")
            }
        } catch (_: Exception) {
            SyncOutcome(false, "GitHub API", "تعذر الاتصال بـ GitHub.")
        }
    }

    private fun pullViaApi(folder: File, binding: FolderRepoBinding, backup: File?): SyncOutcome {
        return try {
            val encodedBranch = encodePathSegments(binding.branch)
            val treeUrl = URL("https://api.github.com/repos/${binding.repoSlug}/git/trees/$encodedBranch?recursive=1")
            val conn = openGitHubConn(treeUrl, "GET")
            val code = conn.responseCode
            if (code !in 200..299) {
                return SyncOutcome(false, "GitHub API", "فشل قراءة شجرة المستودع (HTTP $code).", backup)
            }
            val json = JSONObject(readStreamSafe(conn.inputStream))
            val tree = json.optJSONArray("tree") ?: JSONArray()
            var downloaded = 0
            for (i in 0 until tree.length()) {
                val item = tree.getJSONObject(i)
                if (item.optString("type") != "blob") continue
                val relPath = item.optString("path")
                if (relPath == ".git" || relPath.startsWith(".git/") || relPath.startsWith(".yweb_backups") || relPath.startsWith(".backups") || relPath.startsWith(".yweb_trash") || relPath == ".yweb_ws_id" || relPath == ".git-credentials") continue
                val size = item.optInt("size", 0)
                if (size > 512 * 1024) continue

                val encodedRel = encodePathSegments(relPath)
                val encRef = URLEncoder.encode(binding.branch, "UTF-8").replace("+", "%20")
                val fileUrl = URL("https://api.github.com/repos/${binding.repoSlug}/contents/$encodedRel?ref=$encRef")
                val fConn = openGitHubConn(fileUrl, "GET")
                if (fConn.responseCode in 200..299) {
                    val fObj = JSONObject(readStreamSafe(fConn.inputStream))
                    val b64 = fObj.optString("content", "").replace("\n", "")
                    if (b64.isNotEmpty()) {
                        val bytes = Base64.decode(b64, Base64.DEFAULT)
                        val dest = File(folder, relPath)
                        dest.parentFile?.mkdirs()
                        dest.writeBytes(bytes)
                        downloaded++
                    }
                }
            }
            SyncOutcome(true, "GitHub API Fallback", "تم سحب $downloaded ملفات إلى المجلد (مع نسخة احتياطية).", backup)
        } catch (_: Exception) {
            SyncOutcome(false, "GitHub API Fallback", "خطأ أثناء السحب عبر API.", backup)
        }
    }

    private fun pushFilesViaApi(
        folder: File,
        binding: FolderRepoBinding,
        files: List<File>,
        commitMessage: String
    ): SyncOutcome {
        val token = getToken()
        if (token.isEmpty()) {
            return SyncOutcome(false, "GitHub API", "يلزم إدخال Personal Access Token محلياً للرفع عبر API.")
        }
        var uploaded = 0
        val errors = mutableListOf<String>()

        for (file in files) {
            try {
                val rel = file.relativeTo(folder).path.replace("\\", "/")
                val encodedRel = encodePathSegments(rel)
                val encRef = URLEncoder.encode(binding.branch, "UTF-8").replace("+", "%20")
                val apiUrl = URL("https://api.github.com/repos/${binding.repoSlug}/contents/$encodedRel")
                var existingSha: String? = null
                val checkConn = openGitHubConn(URL("$apiUrl?ref=$encRef"), "GET")
                if (checkConn.responseCode == 200) {
                    existingSha = JSONObject(readStreamSafe(checkConn.inputStream)).optString("sha", "")
                        .takeIf { it.isNotBlank() }
                }

                val payload = JSONObject().apply {
                    put("message", commitMessage)
                    put("branch", binding.branch)
                    put("content", Base64.encodeToString(file.readBytes(), Base64.NO_WRAP))
                    if (existingSha != null) put("sha", existingSha)
                }

                val putConn = openGitHubConn(apiUrl, "PUT").apply {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
                putConn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                val resp = putConn.responseCode
                if (resp in 200..299) {
                    uploaded++
                } else {
                    errors.add("$rel (HTTP $resp)")
                }
            } catch (_: Exception) {
                errors.add("${file.name}: تعذر إتمام الطلب")
            }
        }

        val ok = uploaded > 0 && errors.isEmpty()
        val msg = buildString {
            append("تم رفع $uploaded من أصل ${files.size} ملفات عبر GitHub API.")
            if (errors.isNotEmpty()) append("\nأخطاء: ${errors.take(3).joinToString(", ")}")
        }
        return SyncOutcome(ok, "GitHub API", msg)
    }

    private fun openGitHubConn(url: URL, method: String): HttpURLConnection {
        return (url.openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 12_000
            readTimeout = 20_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "Y-web-IDE-4.2")
            val token = getToken()
            if (token.isNotEmpty()) {
                setRequestProperty("Authorization", "Bearer $token")
            }
        }
    }

    private fun readStreamSafe(stream: java.io.InputStream?): String {
        if (stream == null) return ""
        return stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    }

    private fun copyRecursivelySafe(src: File, dst: File) {
        if (src.isDirectory) {
            dst.mkdirs()
            src.listFiles().orEmpty().forEach { child ->
                if (child.name != ".git" && child.name != ".yweb_backups" && child.name != ".yweb_trash" && child.name != ".git-credentials" && child.name != "keystore.properties" && !child.name.endsWith(".jks") && !child.name.endsWith(".keystore")) {
                    copyRecursivelySafe(child, File(dst, child.name))
                }
            }
        } else if (src.length() <= 5 * 1024 * 1024) {
            dst.parentFile?.mkdirs()
            src.copyTo(dst, overwrite = true)
        }
    }

    private fun collectTextFiles(root: File, dir: File, out: MutableList<File>, limit: Int) {
        if (out.size >= limit) return
        dir.listFiles().orEmpty().sortedBy { it.name }.forEach { f ->
            if (out.size >= limit) return
            if (f.name == ".git" || f.name == ".yweb_backups" || f.name == ".backups" || f.name == ".yweb_trash" || f.name == ".yweb_ws_id" || f.name == ".git-credentials" || f.name == "keystore.properties" || f.name.endsWith(".jks") || f.name.endsWith(".keystore")) return@forEach
            if (f.isDirectory) {
                collectTextFiles(root, f, out, limit)
            } else if (f.length() <= 512 * 1024) {
                out.add(f)
            }
        }
    }

    private fun bindingKey(folder: File): String = "gh_bind_${folder.absolutePath.hashCode()}"

    private fun encodePathSegments(path: String): String {
        return path.split("/").joinToString("/") { seg ->
            URLEncoder.encode(seg, "UTF-8").replace("+", "%20")
        }
    }

    private fun escapeShell(value: String): String = "'" + value.replace("'", "'\"'\"'") + "'"

    companion object {
        const val TERMUX_RUN_PERMISSION = "com.termux.permission.RUN_COMMAND"
        private const val KEY_GH_PAT = "yweb_github_pat_local"
    }
}
