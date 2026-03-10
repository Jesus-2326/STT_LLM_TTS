package com.example.procesadorvozcomparation.data.engines.llm

import android.util.Log
import com.example.procesadorvozcomparation.data.network.llm.ChatMessage
import com.example.procesadorvozcomparation.data.network.llm.ChatRequest
import com.example.procesadorvozcomparation.data.network.llm.GroqApi
import com.example.procesadorvozcomparation.domain.engines.ChatTurn
import com.example.procesadorvozcomparation.domain.engines.LlmEngine
import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import retrofit2.HttpException

/**
 * LLM engine backed by the Groq Chat Completions API (llama3-8b-8192), using SSE streaming.
 *
 * Groq is wire-compatible with the OpenAI Chat Completions SSE format;
 * only the base URL (https://api.groq.com/openai/) and model name differ.
 */
class GroqLlmEngine(private val api: GroqApi) : LlmEngine {

    override fun sendMessage(
        systemPrompt: String,
        history: List<ChatTurn>,
        userMessage: String,
    ): Flow<String> = flow {
        Log.d(TAG, "Sending to Groq | history=${history.size} turns | \"${userMessage.take(60)}\"")

        val messages = buildList {
            add(ChatMessage(role = "system", content = systemPrompt))
            history.forEach { turn ->
                add(ChatMessage(role = turn.role, content = turn.content))
            }
            add(ChatMessage(role = "user", content = userMessage))
        }

        val responseBody = try {
            api.chatCompletionStream(
                ChatRequest(model = "llama-3.1-8b-instant", messages = messages, stream = true)
            )
        } catch (e: HttpException) {
            val errorBody = e.response()?.errorBody()?.string() ?: e.message()
            val msg = "Groq HTTP ${e.code()}: $errorBody"
            Log.e(TAG, msg)
            throw Exception(msg)
        }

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
        Log.d(TAG, "Groq stream complete")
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
        private const val TAG = "GroqLlmEngine"
        private val gson = Gson()
    }
}
