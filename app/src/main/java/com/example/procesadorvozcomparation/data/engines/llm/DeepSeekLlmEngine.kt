package com.example.procesadorvozcomparation.data.engines.llm

import android.util.Log
import com.example.procesadorvozcomparation.data.network.llm.ChatMessage
import com.example.procesadorvozcomparation.data.network.llm.ChatRequest
import com.example.procesadorvozcomparation.data.network.llm.DeepSeekApi
import com.example.procesadorvozcomparation.domain.engines.ChatTurn
import com.example.procesadorvozcomparation.domain.engines.LlmEngine
import com.example.procesadorvozcomparation.domain.engines.LlmResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

/**
 * LLM engine backed by the DeepSeek Chat API (deepseek-chat).
 *
 * DeepSeek is wire-compatible with the OpenAI Chat Completions format;
 * only the base URL and model name differ. Message construction is identical:
 *   1. system  — [systemPrompt]
 *   2. user/assistant — [history] turns
 *   3. user    — [userMessage]
 *
 * API key: set DEEPSEEK_API_KEY in local.properties.
 */
class DeepSeekLlmEngine(private val api: DeepSeekApi) : LlmEngine {

    override fun sendMessage(
        systemPrompt: String,
        history: List<ChatTurn>,
        userMessage: String,
    ): Flow<LlmResult> = flow {
        val startTime = System.currentTimeMillis()
        Log.d(TAG, "Sending to DeepSeek | history=${history.size} turns | \"${userMessage.take(60)}\"")

        val messages = buildList {
            add(ChatMessage(role = "system", content = systemPrompt))
            history.forEach { turn ->
                add(ChatMessage(role = turn.role, content = turn.content))
            }
            add(ChatMessage(role = "user", content = userMessage))
        }

        try {
            val response = api.chatCompletion(
                ChatRequest(model = "deepseek-chat", messages = messages)
            )
            val text = response.choices.firstOrNull()?.message?.content.orEmpty()
            Log.d(TAG, "DeepSeek response (${text.length} chars, ${System.currentTimeMillis() - startTime} ms)")
            emit(LlmResult.Complete(text, System.currentTimeMillis() - startTime))
        } catch (e: Exception) {
            Log.e(TAG, "DeepSeek request failed", e)
            emit(LlmResult.Error(e.message ?: "DeepSeek error", e))
        }
    }.flowOn(Dispatchers.IO)

    companion object {
        private const val TAG = "DeepSeekLlmEngine"
    }
}
