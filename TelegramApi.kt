package com.palaniali13.smscallbridge

import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class TgResult(val ok: Boolean, val description: String)

data class UpdatesResult(
    val ok: Boolean,
    val updates: List<JSONObject>,
    val description: String
)

data class ChatDetectResult(val chatId: String?, val title: String?, val error: String? = null)

class TelegramApi(private val token: String) {

    private fun apiUrl(method: String): String = "https://api.telegram.org/bot$token/$method"

    private fun execute(method: String, request: Request): TgResult {
        return try {
            client.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                val json = try {
                    JSONObject(raw)
                } catch (_: Exception) {
                    null
                }
                val ok = response.isSuccessful && json?.optBoolean("ok", false) == true
                val rawDescription = json?.optString("description", "").orEmpty()
                val description = if (rawDescription.isBlank() || rawDescription == "null") {
                    if (ok) "OK" else "HTTP ${response.code}"
                } else {
                    rawDescription
                }
                TgResult(ok, description)
            }
        } catch (e: Exception) {
            TgResult(false, e.message ?: e.javaClass.simpleName)
        }
    }

    fun getMe(): TgResult = execute("getMe", Request.Builder().url(apiUrl("getMe")).get().build())

    fun deleteWebhook(): TgResult =
        execute("deleteWebhook", Request.Builder().url(apiUrl("deleteWebhook")).get().build())

    fun sendMessage(chatId: String, text: String): TgResult {
        val body = FormBody.Builder()
            .add("chat_id", chatId)
            .add("text", text)
            .add("disable_web_page_preview", "true")
            .build()
        return execute("sendMessage", Request.Builder().url(apiUrl("sendMessage")).post(body).build())
    }

    fun sendDocument(
        chatId: String,
        filename: String,
        content: String,
        caption: String,
        mime: String = "text/plain; charset=utf-8"
    ): TgResult {
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("chat_id", chatId)
            .addFormDataPart("caption", caption)
            .addFormDataPart(
                "document",
                filename,
                content.toByteArray(Charsets.UTF_8).toRequestBody(mime.toMediaType())
            )
            .build()
        return execute("sendDocument", Request.Builder().url(apiUrl("sendDocument")).post(body).build())
    }

    fun getUpdates(offset: Long, timeoutSeconds: Int = 50): UpdatesResult {
        val url = apiUrl("getUpdates") +
            "?offset=$offset&timeout=$timeoutSeconds&allowed_updates=%5B%22message%22%5D"
        return try {
            client.newCall(Request.Builder().url(url).get().build()).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                val json = try {
                    JSONObject(raw)
                } catch (_: Exception) {
                    null
                }
                if (!response.isSuccessful || json == null || json.optBoolean("ok", false) != true) {
                    val rawDescription = json?.optString("description", "").orEmpty()
                    val description = if (rawDescription.isBlank() || rawDescription == "null") {
                        "HTTP ${response.code}"
                    } else {
                        rawDescription
                    }
                    return UpdatesResult(false, emptyList(), description)
                }
                val array = json.optJSONArray("result") ?: JSONArray()
                val updates = ArrayList<JSONObject>(array.length())
                for (i in 0 until array.length()) {
                    array.optJSONObject(i)?.let { updates.add(it) }
                }
                UpdatesResult(true, updates, "OK")
            }
        } catch (e: Exception) {
            UpdatesResult(false, emptyList(), e.message ?: e.javaClass.simpleName)
        }
    }

    fun detectChatId(): ChatDetectResult {
        var result = getUpdates(0, 0)
        if (result.ok && result.updates.isEmpty()) {
            result = getUpdates(-1, 0)
        }
        if (!result.ok) {
            return ChatDetectResult(null, null, result.description)
        }
        for (update in result.updates.asReversed()) {
            val message = update.optJSONObject("message") ?: continue
            val chat = message.optJSONObject("chat") ?: continue
            val id = chat.opt("id")?.toString()
            if (!id.isNullOrBlank() && id != "null") {
                val title = chat.optString("title", "").ifBlank {
                    chat.optString("username", "").ifBlank {
                        chat.optString("first_name", "")
                    }
                }
                return ChatDetectResult(id, title)
            }
        }
        return ChatDetectResult(
            null,
            null,
            "No recent message found. Telegram me apne bot ko /start bhejein, phir Detect Chat ID dabayein."
        )
    }

    companion object {
        private val client: OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(70, TimeUnit.SECONDS)
            .writeTimeout(180, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }
}
