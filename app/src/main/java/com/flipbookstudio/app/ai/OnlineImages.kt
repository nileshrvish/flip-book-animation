package com.flipbookstudio.app.ai

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** An online image service with an OpenAI-style "images/generations" endpoint. */
enum class Provider(val label: String, val baseUrl: String, val defaultModel: String, val keyHint: String) {
    OPENAI("OpenAI", "https://api.openai.com/v1", "gpt-image-2.6-flare", "sk-…  (platform.openai.com → API keys)"),
    TOGETHER("Together AI (FLUX, cheaper)", "https://api.together.xyz/v1", "black-forest-labs/FLUX.1-schnell", "Key from api.together.ai → Settings → API keys"),
    CUSTOM("Other (OpenAI-compatible)", "", "", "API key of that service"),
}

class OnlineSettings(
    val provider: Provider,
    val apiKey: String,
    val model: String,
    /** Only for [Provider.CUSTOM]. */
    val baseUrl: String,
)

/** Makes one picture per prompt with an online service. */
class OnlineImages(private val s: OnlineSettings) {

    class ServiceError(msg: String) : IOException(msg)

    private val base = (if (s.provider == Provider.CUSTOM) s.baseUrl else s.provider.baseUrl).trimEnd('/')
    private val model = s.model.ifBlank { s.provider.defaultModel }

    fun generate(prompt: String, seed: Long): Bitmap {
        val body = JSONObject().put("model", model).put("prompt", prompt).put("n", 1)
        when (s.provider) {
            Provider.TOGETHER -> body.put("width", 768).put("height", 1344).put("steps", 4)
                .put("seed", seed % Int.MAX_VALUE).put("response_format", "b64_json")
            else -> body.put("size", "1024x1536").put("quality", "medium")
        }
        val json = try {
            post("$base/images/generations", body)
        } catch (e: ServiceError) {
            // some models only take an aspect ratio instead of a size
            if (s.provider != Provider.TOGETHER) throw e
            body.remove("width"); body.remove("height"); body.put("aspect_ratio", "9:16")
            post("$base/images/generations", body)
        }
        val item = json.getJSONArray("data").getJSONObject(0)
        val bytes = when {
            item.has("b64_json") && !item.isNull("b64_json") -> Base64.decode(item.getString("b64_json"), Base64.DEFAULT)
            item.has("url") -> download(item.getString("url"))
            else -> throw ServiceError("The image service sent no picture")
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: throw ServiceError("Could not read the picture from the image service")
    }

    private fun post(url: String, body: JSONObject): JSONObject {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.connectTimeout = 30_000
            c.readTimeout = 180_000
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("Authorization", "Bearer ${s.apiKey.trim()}")
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.readText() ?: ""
            if (code !in 200..299) {
                val msg = runCatching { JSONObject(text).optJSONObject("error")?.optString("message") }.getOrNull()
                    ?: text.take(300)
                throw ServiceError(when (code) {
                    401, 403 -> "The API key was not accepted ($code). Check the key in AI settings."
                    429 -> "The image service says: too many requests or no credit left (429). $msg"
                    else -> "The image service said ($code): $msg"
                })
            }
            return JSONObject(text)
        } finally {
            c.disconnect()
        }
    }

    private fun download(url: String): ByteArray {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 30_000; c.readTimeout = 120_000
            if (c.responseCode !in 200..299) throw ServiceError("Could not download the picture (${c.responseCode})")
            return c.inputStream.use { it.readBytes() }
        } finally {
            c.disconnect()
        }
    }
}
