package com.yweb.ide

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class DiagnosticItem(
    val line: Int,
    val message: String,
    val isError: Boolean
)

object ProjectDiagnostics {

    private val htmlAssetRe = Regex("""(?:src|href)\s*=\s*["']([^"'#?]+)["']""", RegexOption.IGNORE_CASE)
    private val phpIncludeRe = Regex("""\b(?:require|require_once|include|include_once)\s*\(?\s*["']([^"']+)["']""")

    fun analyze(text: String, file: File, projectRoot: File): List<DiagnosticItem> {
        val out = ArrayList<DiagnosticItem>()
        val ext = file.extension.lowercase()
        val lines = text.split("\n")

        if (ext == "json") {
            val t = text.trim()
            try {
                when {
                    t.startsWith("{") -> JSONObject(t)
                    t.startsWith("[") -> JSONArray(t)
                    t.isNotEmpty() -> out.add(DiagnosticItem(1, "ملف JSON يجب أن يبدأ بـ { أو [", true))
                }
            } catch (e: Exception) {
                out.add(DiagnosticItem(1, "خطأ JSON: ${e.message ?: "صيغة غير صالحة"}", true))
            }
        }

        if (ext == "php") {
            var inPhp = false
            lines.forEachIndexed { idx, line ->
                val t = line.trim()
                if (t.isEmpty() || t.startsWith("//") || t.startsWith("#") || t.startsWith("/*") || t.startsWith("*")) {
                    return@forEachIndexed
                }
                val hasOpen = Regex("""<\?(?!xml)""", RegexOption.IGNORE_CASE).containsMatchIn(t)
                if (hasOpen) inPhp = true
                val stripped = t.substringBefore("//").trimEnd()
                val endsClean = stripped.endsWith(";") || stripped.endsWith("{") || stripped.endsWith("}") ||
                    stripped.endsWith("[") || stripped.endsWith("(") || stripped.endsWith(",") ||
                    stripped.endsWith("?>") || stripped.endsWith("=>") || stripped.endsWith(":") ||
                    stripped.endsWith(".") || stripped.endsWith("->") || stripped.endsWith("&&") ||
                    stripped.endsWith("||") || stripped.endsWith("?")
                if (inPhp && (stripped.startsWith("$") || stripped.startsWith("echo ") || stripped.startsWith("return ")) &&
                    !endsClean
                ) {
                    out.add(DiagnosticItem(idx + 1, "متوقع فاصلة منقوطة ';' في نهاية السطر ${idx + 1}", true))
                }
                if (t.contains("?>")) inPhp = false
            }
        }

        if (ext in setOf("css", "js", "mjs", "ts", "php")) {
            var brace = 0
            lines.forEach { l ->
                brace += l.count { it == '{' }
                brace -= l.count { it == '}' }
            }
            if (brace != 0) {
                out.add(DiagnosticItem(lines.size.coerceAtLeast(1), "عدم تطابق الأقواس المعقوفة { } (الفرق: $brace)", true))
            }
        }

        if (ext in setOf("html", "htm")) {
            val tagsToCheck = listOf("div", "form", "section", "script", "style", "table")
            for (tag in tagsToCheck) {
                val opens = Regex("""<$tag\b""", RegexOption.IGNORE_CASE).findAll(text).count()
                val closes = Regex("""</$tag\s*>""", RegexOption.IGNORE_CASE).findAll(text).count()
                if (opens != closes) {
                    out.add(DiagnosticItem(1, "عدم تطابق وسوم <$tag> ($opens فتح / $closes إغلاق)", false))
                }
            }
        }

        if (ext in setOf("html", "htm", "php")) {
            val baseDir = file.parentFile ?: projectRoot
            lines.forEachIndexed { idx, line ->
                htmlAssetRe.findAll(line).forEach { m ->
                    val ref = m.groupValues[1].trim()
                    if (isLocalRelativeRef(ref)) {
                        val target = File(baseDir, ref)
                        val altTarget = File(projectRoot, ref.trimStart('/'))
                        if (!target.exists() && !altTarget.exists()) {
                            out.add(DiagnosticItem(idx + 1, "ملف مفقود (404 محتمل): $ref", false))
                        }
                    }
                }
                if (ext == "php") {
                    phpIncludeRe.findAll(line).forEach { m ->
                        val ref = m.groupValues[1].trim()
                        if (isLocalRelativeRef(ref)) {
                            val target = File(baseDir, ref)
                            val altTarget = File(projectRoot, ref.trimStart('/'))
                            if (!target.exists() && !altTarget.exists()) {
                                out.add(DiagnosticItem(idx + 1, "ملف PHP مضمّن غير موجود: $ref", true))
                            }
                        }
                    }
                }
            }
        }

        return out
    }

    private fun isLocalRelativeRef(ref: String): Boolean {
        if (ref.isEmpty()) return false
        val low = ref.lowercase()
        if (low.startsWith("http://") || low.startsWith("https://") ||
            low.startsWith("mailto:") || low.startsWith("tel:") ||
            low.startsWith("javascript:") || low.startsWith("data:") ||
            low.startsWith("#") || low.contains("<?") || low.contains("$")
        ) return false
        return true
    }

    fun applyQuickFix(text: String, ext: String, tabSize: Int): String {
        if (ext.lowercase() == "php") {
            return text.split("\n").joinToString("\n") { line ->
                val t = line.trim()
                if ((t.startsWith("$") || t.startsWith("echo ") || t.startsWith("return ")) &&
                    !t.endsWith(";") && !t.endsWith("{") && !t.endsWith("}") &&
                    !t.endsWith("[") && !t.endsWith(",") && !t.endsWith("?>") && !t.endsWith("=>")
                ) {
                    "$line;"
                } else {
                    line
                }
            }
        }
        return CodeFormatter.format(text, ext, tabSize)
    }
}
