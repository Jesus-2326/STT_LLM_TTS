package com.example.procesadorvozcomparation.data.engines.llm

import android.util.Log
import com.example.procesadorvozcomparation.data.network.llm.ChatMessage
import com.example.procesadorvozcomparation.data.network.llm.ChatRequest
import com.example.procesadorvozcomparation.data.network.llm.DeepSeekApi
import com.example.procesadorvozcomparation.domain.engines.ChatTurn
import com.example.procesadorvozcomparation.domain.engines.LlmEngine
import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

/**
 * LLM engine backed by the DeepSeek Chat API (deepseek-chat), using SSE streaming.
 *
 * DeepSeek is wire-compatible with the OpenAI Chat Completions SSE format;
 * only the base URL (https://api.deepseek.com/) and model name differ.
 */
class DeepSeekLlmEngine(private val api: DeepSeekApi) : LlmEngine {

    override fun sendMessage(
        systemPrompt: String,
        history: List<ChatTurn>,
        userMessage: String,
    ): Flow<String> = flow {
        Log.d(TAG, "Sending to DeepSeek | history=${history.size} turns | \"${userMessage.take(60)}\"")

        val messages = buildList {
            add(ChatMessage(role = "system", content = systemPrompt))
            history.forEach { turn ->
                add(ChatMessage(role = turn.role, content = turn.content))
            }
            add(ChatMessage(role = "user", content = userMessage))
        }

        val responseBody = api.chatCompletionStream(
            ChatRequest(model = "deepseek-chat", messages = messages, stream = true)
        )

        responseBody.use { body ->
            val source = body.source()
            while (!source.exhausted()) {
                val line = source.readUtf8Line() ?: break
                if (!line.startsWith("data: ")) continue
                val json = line.removePrefix("data: ").trim()
                if (json == "[DONE]") break
                try {
                    val chunk = gson.fromJson(json, SseChunk::class.java)
                    val text = chunk.choices?.firstOrNull()?.delta?.content
                    if (!text.isNullOrEmpty()) emit(text)
                } catch (e: Exception) {
                    Log.w(TAG, "Could not parse SSE chunk: ${json.take(100)}")
                }
            }
        }
        Log.d(TAG, "DeepSeek stream complete")
    }.flowOn(Dispatchers.IO)

    // ── Private SSE response models ───────────────────────────────────────────

    private data class SseChunk(
        @SerializedName("choices") val choices: List<SseChoice>?,
    )

    private data class SseChoice(
        @SerializedName("delta") val delta: SseDelta?,
    )

    private data class SseDelta(
        @SerializedName("content") val content: String?,
    )

    companion object {
        private const val TAG = "DeepSeekLlmEngine"
        private val gson = Gson()
    }
}
