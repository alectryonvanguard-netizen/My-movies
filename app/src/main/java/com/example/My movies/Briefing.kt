package com.mymovie.app.ai

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Short briefing of today's headlines using the user's own Groq key. It only sees headlines, never article text. */
object Briefing {
    suspend fun create(client: OkHttpClient, key: String, headlines: List<String>): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject()
                .put("model", "llama-3.1-8b-instant").put("temperature", 0.3).put("max_tokens", 450)
                .put("messages", JSONArray()
                    .put(JSONObject().put("role", "system").put("content",
                        "You write a short news briefing from headlines. Use only the provided headlines, never add facts or details that are not in them. At most 5 short bullet points grouped as Movies and Sports."))
                    .put(JSONObject().put("role", "user").put("content", "Headlines:\n" + headlines.joinToString("\n") { "- $it" })))
            val req = Request.Builder().url("https://api.groq.com/openai/v1/chat/completions")
                .header("Authorization", "Bearer $key")
                .post(body.toString().toRequestBody("application/json".toMediaType())).build()
            client.newBuilder().callTimeout(30, TimeUnit.SECONDS).build().newCall(req).execute().use { r ->
                val text = r.body?.string().orEmpty()
                if (r.code == 401) error("Groq rejected the key. Check it in Settings.")
                if (!r.isSuccessful) error("The AI service answered with an error (${r.code}).")
                JSONObject(text).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content").trim()
            }
        }
    }
}
