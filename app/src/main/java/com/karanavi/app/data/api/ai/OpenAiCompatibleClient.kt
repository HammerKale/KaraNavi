package com.karanavi.app.data.api.ai

import com.karanavi.app.data.api.ApiClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@Serializable
data class ChatCompletionRequest(
    val model: String,
    val messages: List<ChatMessage>,
    val temperature: Double = 0.1,
    @SerialName("response_format") val responseFormat: ResponseFormat? = null
)

@Serializable
data class ChatMessage(
    val role: String,
    val content: String
)

@Serializable
data class ResponseFormat(
    val type: String = "json_object"
)

@Serializable
data class ChatCompletionResponse(
    val choices: List<ChatChoice>? = null,
    val error: ApiError? = null
)

@Serializable
data class ChatChoice(
    val message: ChatMessage? = null
)

@Serializable
data class ApiError(
    val message: String? = null,
    val type: String? = null
)

@Serializable
data class ModelListResponse(
    val data: List<ModelItem>? = null
)

@Serializable
data class ModelItem(
    val id: String
)

typealias AiCleanedSong = com.karanavi.app.domain.sync.CleanedSongResult

@Serializable
data class AiCleanBatchResult(
    val items: List<AiCleanedSong> = emptyList()
)

class OpenAiCompatibleClient(
    baseOkHttpClient: OkHttpClient = ApiClient.baseOkHttpClient,
    private val json: Json = ApiClient.sharedJson
) {
    private val JSON_MEDIA_TYPE = "application/json".toMediaType()

    private val httpClient: OkHttpClient by lazy {
        baseOkHttpClient.newBuilder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    private suspend fun Call.awaitResponse(): Response = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation { cancel() }
        enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (!cont.isCancelled) cont.resumeWithException(e)
            }

            override fun onResponse(call: Call, response: Response) {
                if (cont.isCancelled) {
                    response.close()
                } else {
                    cont.resume(response)
                }
            }
        })
    }

    private fun normalizeEndpoint(baseUrl: String, path: String): String {
        val cleanBaseUrl = baseUrl.trim().trimEnd('/')
        if (cleanBaseUrl.endsWith("/chat/completions") && path == "chat/completions") {
            return cleanBaseUrl
        }
        if (cleanBaseUrl.endsWith("/models") && path == "models") {
            return cleanBaseUrl
        }
        val hasVersionOrApiSuffix = cleanBaseUrl.endsWith("/v1") ||
                cleanBaseUrl.endsWith("/v1beta") ||
                cleanBaseUrl.endsWith("/v2") ||
                cleanBaseUrl.endsWith("/v3") ||
                cleanBaseUrl.endsWith("/v4") ||
                cleanBaseUrl.endsWith("/openai")
        return if (hasVersionOrApiSuffix) {
            "$cleanBaseUrl/$path"
        } else {
            "$cleanBaseUrl/v1/$path"
        }
    }

    /**
     * 发送结构化 JSON 对话请求（支持协程取消立即中断 HTTP 请求）
     */
    suspend fun chatCompletion(
        baseUrl: String,
        apiKey: String,
        model: String,
        prompt: String,
        systemPrompt: String = "你是一个专业的音乐元数据整理与卡拉OK曲库标注专家。你的任务是从杂乱的 Bilibili 视频标题和标签信息中，精准提取歌曲名称、真实歌手/声优姓名、所属企划/IP以及语言。严格按照用户要求的 JSON 格式输出结果，不要包含任何 markdown 或冗余文本。"
    ): String? {
        val endpoint = normalizeEndpoint(baseUrl, "chat/completions")

        val requestBody = ChatCompletionRequest(
            model = model.ifBlank { "deepseek-chat" },
            messages = listOf(
                ChatMessage(role = "system", content = systemPrompt),
                ChatMessage(role = "user", content = prompt)
            ),
            temperature = 0.1
        )

        val jsonString = json.encodeToString(ChatCompletionRequest.serializer(), requestBody)
        val request = Request.Builder()
            .url(endpoint)
            .addHeader("Authorization", "Bearer ${apiKey.trim()}")
            .addHeader("Content-Type", "application/json")
            .post(jsonString.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        httpClient.newCall(request).awaitResponse().use { response ->
            val responseBody = response.body?.string() ?: return null
            if (!response.isSuccessful) {
                throw IllegalStateException(
                    com.karanavi.app.domain.model.UserErrorFormatter.formatHttpError(
                        statusCode = response.code,
                        rawBody = responseBody,
                        contextLabel = "AI 服务调用"
                    )
                )
            }
            val parsed = json.decodeFromString(ChatCompletionResponse.serializer(), responseBody)
            return parsed.choices?.firstOrNull()?.message?.content
        }
    }

    /**
     * 测试 API 连通性（发送一次极简 ping 请求并测量耗时）
     * 返回成功的耗时毫秒数，或抛出具体错误
     */
    suspend fun testConnection(
        baseUrl: String,
        apiKey: String,
        model: String
    ): Result<Long> {
        return try {
            val startTime = System.currentTimeMillis()
            val endpoint = normalizeEndpoint(baseUrl, "chat/completions")

            val requestBody = ChatCompletionRequest(
                model = model.ifBlank { "deepseek-chat" },
                messages = listOf(
                    ChatMessage(role = "user", content = "hi")
                ),
                temperature = 0.1
            )

            val jsonString = json.encodeToString(ChatCompletionRequest.serializer(), requestBody)
            val request = Request.Builder()
                .url(endpoint)
                .addHeader("Authorization", "Bearer ${apiKey.trim()}")
                .addHeader("Content-Type", "application/json")
                .post(jsonString.toRequestBody(JSON_MEDIA_TYPE))
                .build()

            httpClient.newCall(request).awaitResponse().use { response ->
                val latency = System.currentTimeMillis() - startTime
                val body = response.body?.string() ?: ""

                if (response.isSuccessful) {
                    Result.success(latency)
                } else {
                    Result.failure(
                        IllegalStateException(
                            com.karanavi.app.domain.model.UserErrorFormatter.formatHttpError(
                                statusCode = response.code,
                                rawBody = body,
                                contextLabel = "连通性检测"
                            )
                        )
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * 拉取当前 API Key 在该服务商可用的模型列表 (GET /v1/models)
     */
    suspend fun fetchAvailableModels(
        baseUrl: String,
        apiKey: String
    ): Result<List<String>> {
        return try {
            val endpoint = normalizeEndpoint(baseUrl, "models")
            val request = Request.Builder()
                .url(endpoint)
                .addHeader("Authorization", "Bearer ${apiKey.trim()}")
                .get()
                .build()

            httpClient.newCall(request).awaitResponse().use { response ->
                val body = response.body?.string() ?: ""

                if (response.isSuccessful) {
                    val parsed = json.decodeFromString(ModelListResponse.serializer(), body)
                    val modelNames = parsed.data?.map { it.id.removePrefix("models/") }?.distinct()?.sorted() ?: emptyList()
                    Result.success(modelNames)
                } else {
                    Result.failure(
                        IllegalStateException(
                            com.karanavi.app.domain.model.UserErrorFormatter.formatHttpError(
                                statusCode = response.code,
                                rawBody = body,
                                contextLabel = "模型列表获取"
                            )
                        )
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
