package com.custom.quickanki.data.ai

import com.custom.quickanki.data.prefs.AppPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * 基于 OkHttp 调用 Google Gemini REST API（gemini-2.5-flash），
 * 读取用户在设置页填入的 Gemini API Key，为目标单词或短语生成 <=120 字的极简词源/派生词/辨析笔记。
 */
class GeminiEtymologyService(
    private val appPreferences: AppPreferences,
    private val httpClient: OkHttpClient = defaultHttpClient()
) {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    /**
     * 针对目标词/短语及其语境原句生成不超过 120 字的极简中文词源与辨析。
     */
    suspend fun generateEtymologyNote(
        targetWord: String,
        contextSentence: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val apiKey = appPreferences.geminiApiKey.trim()
        if (apiKey.isEmpty()) {
            return@withContext Result.failure(
                IllegalStateException("请先在主页设置中填写 Gemini API Key")
            )
        }

        val word = targetWord.trim()
        if (word.isEmpty()) {
            return@withContext Result.failure(
                IllegalArgumentException("请先选择要解析的单词或短语")
            )
        }

        val prompt = buildString {
            appendLine("你是精炼的英语词汇记忆专家。请针对目标表达「$word」给出极简中文记忆笔记，严格控制在 120 字以内，不要使用 Markdown 标题或多余寒暄。")
            if (contextSentence.isNotBlank()) {
                appendLine("原句语境：$contextSentence")
            }
            appendLine("请按以下 3 行极简输出（每行不超过 40 字）：")
            appendLine("词源/拆解：核心词根词缀拆解或短语画面感")
            appendLine("派生词族：2-3 个高频同源词及简义")
            appendLine("辨析/搭配：1 组易混词对比或高频固定搭配")
        }

        val requestPayload = buildJsonObject {
            put("contents", buildJsonArray {
                add(buildJsonObject {
                    put("role", "user")
                    put("parts", buildJsonArray {
                        add(buildJsonObject {
                            put("text", prompt)
                        })
                    })
                })
            })
            put("generationConfig", buildJsonObject {
                put("temperature", 0.3)
                put("maxOutputTokens", 280)
            })
        }.toString()

        val request = Request.Builder()
            .url(GEMINI_ENDPOINT)
            .header("Content-Type", "application/json; charset=utf-8")
            .header("x-goog-api-key", apiKey)
            .post(requestPayload.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        runCatching {
            httpClient.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val errorMsg = parseApiErrorMessage(rawBody)
                        ?: "Gemini 接口返回错误 (${response.code})"
                    error(errorMsg)
                }

                val generated = parseGeneratedText(rawBody)
                    ?.replace("```", "")
                    ?.trim()
                if (generated.isNullOrEmpty()) {
                    error("Gemini 未返回有效内容，请稍后重试")
                }
                generated
            }
        }
    }

    private fun parseGeneratedText(rawBody: String): String? {
        val root = runCatching { json.parseToJsonElement(rawBody).jsonObject }.getOrNull()
            ?: return null
        val candidates = root["candidates"]?.jsonArray ?: return null
        val firstCandidate = candidates.firstOrNull()?.jsonObject ?: return null
        val parts = firstCandidate["content"]?.jsonObject?.get("parts")?.jsonArray ?: return null
        return parts
            .mapNotNull { part ->
                runCatching { part.jsonObject["text"]?.jsonPrimitive?.contentOrNull }.getOrNull()
            }
            .joinToString("\n")
            .trim()
    }

    private fun parseApiErrorMessage(rawBody: String): String? {
        val root: JsonObject = runCatching { json.parseToJsonElement(rawBody).jsonObject }
            .getOrNull() ?: return null
        return runCatching {
            root["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
        }.getOrNull()
    }

    companion object {
        private const val GEMINI_ENDPOINT =
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultHttpClient(): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .writeTimeout(10, TimeUnit.SECONDS)
                .build()
        }
    }
}
