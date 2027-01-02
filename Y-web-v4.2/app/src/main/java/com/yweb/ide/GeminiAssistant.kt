package com.yweb.ide

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class AiMessage(val role: String, val text: String)

class GeminiAssistant(private val prefs: SharedPreferences) {

    fun getApiKey(): String = prefs.getString(KEY_API, "")?.trim().orEmpty()

    fun saveApiKey(key: String) {
        prefs.edit().putString(KEY_API, key.trim()).apply()
    }

    fun getModel(): String = prefs.getString(KEY_MODEL, DEFAULT_MODEL).orEmpty().ifBlank { DEFAULT_MODEL }

    fun saveModel(model: String) {
        prefs.edit().putString(KEY_MODEL, model.trim().ifBlank { DEFAULT_MODEL }).apply()
    }

    fun loadHistory(): MutableList<AiMessage> {
        val raw = prefs.getString(KEY_HISTORY, "[]") ?: "[]"
        val out = mutableListOf<AiMessage>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                out.add(AiMessage(obj.optString("role"), obj.optString("text")))
            }
        } catch (_: Exception) {
        }
        return out
    }

    fun saveHistory(messages: List<AiMessage>) {
        val trimmed = messages.takeLast(24)
        val arr = JSONArray()
        for (m in trimmed) {
            arr.put(JSONObject().apply {
                put("role", m.role)
                put("text", m.text)
            })
        }
        prefs.edit().putString(KEY_HISTORY, arr.toString()).apply()
    }

    fun clearHistory() {
        prefs.edit().remove(KEY_HISTORY).apply()
    }

    fun askGemini(prompt: String, codeContext: String? = null, fileName: String? = null): Result<String> {
        val key = getApiKey()
        if (key.isEmpty()) {
            return Result.failure(IllegalStateException("لم يتم إدخال مفتاح Gemini API. أضفه من إعدادات المساعد أولاً."))
        }
        val model = getModel()
        val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$key"

        val fullPrompt = buildString {
            append("أنت مساعد برمجي داخل بيئة Y-web للطلاب. أجب بالعربية بوضوح واختصار عملي.\n")
            if (!fileName.isNullOrBlank()) append("الملف الحالي: $fileName\n")
            if (!codeContext.isNullOrBlank()) {
                append("الكود:\n```\n${codeContext.take(6000)}\n```\n")
            }
            append("السؤال: $prompt")
        }

        return try {
            val payload = JSONObject().apply {
                put("contents", JSONArray().put(
                    JSONObject().put("parts", JSONArray().put(
                        JSONObject().put("text", fullPrompt)
                    ))
                ))
            }
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 30_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
            conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()

            if (code in 200..299) {
                val json = JSONObject(body)
                val text = json.optJSONArray("candidates")
                    ?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                    ?.optJSONObject(0)
                    ?.optString("text")
                    .orEmpty()
                if (text.isBlank()) {
                    Result.failure(RuntimeException("لم يُرجع Gemini نصاً في الاستجابة."))
                } else {
                    Result.success(text.trim())
                }
            } else {
                val hint = when (code) {
                    401, 403 -> "مفتاح Gemini غير صالح أو غير مفعّل (HTTP $code)."
                    404 -> "النموذج ($model) أو المسار غير متاح (HTTP 404)."
                    429 -> "تم تجاوز حد الطلبات المؤقت لحصة Gemini (HTTP 429)."
                    else -> "خطأ من خادم Gemini (HTTP $code)."
                }
                Result.failure(RuntimeException(hint))
            }
        } catch (e: Exception) {
            Result.failure(RuntimeException("تعذر الاتصال بـ Gemini: ${e.message}"))
        }
    }

    companion object {
        const val DEFAULT_MODEL = "gemini-2.5-flash"
        private const val KEY_API = "yweb_gemini_api_key_local"
        private const val KEY_MODEL = "yweb_gemini_model"
        private const val KEY_HISTORY = "yweb_gemini_history"
    }
}
