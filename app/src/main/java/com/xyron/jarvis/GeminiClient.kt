package com.xyron.jarvis

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class GeminiException(message: String, val code: Int) : Exception(message)

data class Source(val title: String, val url: String)

data class AiReply(val text: String, val sources: List<Source>, val model: String)

/**
 * Gemini API + "Grounding with Google Search": model khud Google pe search karke
 * taaza jawab deta hai. Free key: aistudio.google.com/apikey
 */
class GeminiClient(private val prefs: Prefs) {

    companion object {
        const val DEFAULT_MODEL = "gemini-flash-latest"
        // Agar ek model band/limit pe ho to agla try hota hai
        val FALLBACK_MODELS = listOf(
            "gemini-flash-latest",
            "gemini-3.5-flash",
            "gemini-flash-lite-latest",
            "gemini-3.5-flash-lite",
            "gemini-2.5-flash"
        )
    }

    private val history = ArrayList<JSONObject>()

    @Volatile
    var lastWorkingModel: String? = null

    @Synchronized
    fun clearHistory() {
        history.clear()
    }

    fun ask(prompt: String, system: String, useSearch: Boolean = true): AiReply {
        val key = prefs.apiKey
        if (key.isBlank()) throw GeminiException("NO_KEY", 0)

        val userMsg = msg("user", prompt)
        val contents = JSONArray()
        synchronized(this) { history.forEach { contents.put(it) } }
        contents.put(userMsg)

        val order = LinkedHashSet<String>()
        order.add(prefs.model.ifBlank { DEFAULT_MODEL })
        lastWorkingModel?.let { order.add(it) }
        order.addAll(FALLBACK_MODELS)

        var lastErr: GeminiException? = null
        for (model in order) {
            val modes = if (useSearch) listOf(true, false) else listOf(false)
            for (search in modes) {
                try {
                    val reply = call(key, model, system, contents, search)
                    lastWorkingModel = model
                    synchronized(this) {
                        history.add(userMsg)
                        history.add(msg("model", reply.text))
                        while (history.size > 16) {
                            history.removeAt(0)
                            history.removeAt(0)
                        }
                    }
                    return reply
                } catch (e: GeminiException) {
                    lastErr = e
                    val m = e.message.orEmpty()
                    if (e.code == 401 || e.code == 403 || (e.code == 400 && m.contains("API key", true))) {
                        throw GeminiException("BAD_KEY", e.code)
                    }
                    if (e.code == 404) break          // model available nahi → agla model
                    if (e.code == 429 && !search) break // is model ki free limit khatam → agla model
                    // baaki (search allowed nahi, 5xx) → bina search / agla model
                }
            }
        }
        throw lastErr ?: GeminiException("AI se jawab nahi aaya", -1)
    }

    private fun msg(role: String, text: String): JSONObject =
        JSONObject().put("role", role).put("parts", JSONArray().put(JSONObject().put("text", text)))

    private fun call(key: String, model: String, system: String, contents: JSONArray, search: Boolean): AiReply {
        val body = JSONObject()
        body.put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
        body.put("contents", contents)
        if (search) body.put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))

        val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
        val conn = url.openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 15000
            conn.readTimeout = 90000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.setRequestProperty("x-goog-api-key", key)
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            if (code !in 200..299) {
                val msg = try {
                    JSONObject(text).optJSONObject("error")?.optString("message")
                } catch (e: Exception) {
                    null
                }
                throw GeminiException(if (msg.isNullOrBlank()) "HTTP $code" else msg, code)
            }
            return parse(text, model)
        } finally {
            conn.disconnect()
        }
    }

    private fun parse(raw: String, model: String): AiReply {
        val json = JSONObject(raw)
        val cands = json.optJSONArray("candidates")
        if (cands == null || cands.length() == 0) {
            val block = json.optJSONObject("promptFeedback")?.optString("blockReason")
            throw GeminiException(if (!block.isNullOrBlank()) "Ye sawal block ho gaya ($block)" else "Khali jawab aaya", 500)
        }
        val c0 = cands.getJSONObject(0)
        val parts = c0.optJSONObject("content")?.optJSONArray("parts")
        val sb = StringBuilder()
        if (parts != null) {
            for (i in 0 until parts.length()) {
                val p = parts.optJSONObject(i) ?: continue
                if (p.optBoolean("thought", false)) continue
                sb.append(p.optString("text", ""))
            }
        }
        val text = sb.toString().trim()
        if (text.isEmpty()) throw GeminiException("Khali jawab aaya", 500)

        val sources = ArrayList<Source>()
        val seen = HashSet<String>()
        val chunks = c0.optJSONObject("groundingMetadata")?.optJSONArray("groundingChunks")
        if (chunks != null) {
            for (i in 0 until chunks.length()) {
                val web = chunks.optJSONObject(i)?.optJSONObject("web") ?: continue
                val uri = web.optString("uri", "")
                val title = web.optString("title", "").ifBlank { "Source" }
                if (uri.isNotBlank() && seen.add(title)) sources.add(Source(title, uri))
                if (sources.size >= 6) break
            }
        }
        return AiReply(text, sources, model)
    }
}
