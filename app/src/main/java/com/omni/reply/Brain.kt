package com.omni.reply

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class Store(context: Context) {
    private val p = context.getSharedPreferences("omni", Context.MODE_PRIVATE)
    var enabled: Boolean
        get() = p.getBoolean("on", false)
        set(v) { p.edit().putBoolean("on", v).apply() }
    operator fun get(k: String): String = p.getString(k, "") ?: ""
    operator fun set(k: String, v: String) { p.edit().putString(k, v).apply() }
    fun log(line: String) { this["log"] = (line + "\n" + this["log"]).lines().take(30).joinToString("\n") }
}

object Brain {
    private fun message(role: String, text: String) = JSONObject().put("role", role).put("content", text)

    /** Blocking call. Tries the free router three times, then uses the away message. */
    fun reply(s: Store, history: List<Pair<String, String>>): String {
        val system = """You are texting as the phone's owner. Copy the language, slang, casing, emoji use and length of their examples.
Never agree to send money, never share passwords or codes, never commit to plans. If unsure, say you'll check later.
Output only the reply text.
True facts: ${s["facts"]}
Examples of how the owner texts:
${s["style"]}"""
        val messages = JSONArray().put(message("system", system))
        history.forEach { messages.put(message(it.first, it.second)) }
        val body = JSONObject().put("model", "openrouter/free").put("messages", messages)
            .put("max_tokens", 1000).toString()
        if (s["key"].isNotBlank()) repeat(3) {
            val result = runCatching {
                val c = URL("https://openrouter.ai/api/v1/chat/completions").openConnection() as HttpURLConnection
                c.connectTimeout = 10_000
                c.readTimeout = 20_000
                c.doOutput = true
                c.setRequestProperty("Authorization", "Bearer ${s["key"].trim()}")
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toByteArray()) }
                val json = JSONObject(c.inputStream.bufferedReader().use { it.readText() })
                val content = json.getJSONArray("choices").getJSONObject(0).getJSONObject("message").opt("content")
                (content as? String)?.trim()
            }
            result.exceptionOrNull()?.let { s.log("API error: ${it.message}") }
            result.getOrNull()?.takeIf { it.isNotBlank() }?.let { return it.take(500) }
        }
        return s["away"].ifBlank { "busy rn, will text u later" }
    }
}
