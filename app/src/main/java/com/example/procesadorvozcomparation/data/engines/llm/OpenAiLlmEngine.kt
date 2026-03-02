package com.example.procesadorvozcomparation.data.engines.llm

import android.util.Log
import com.example.procesadorvozcomparation.data.network.llm.ChatMessage
import com.example.procesadorvozcomparation.data.network.llm.ChatRequest
import com.example.procesadorvozcomparation.data.network.llm.OpenAiApi
import com.example.procesadorvozcomparation.domain.engines.ChatTurn
import com.example.procesadorvozcomparation.domain.engines.LlmEngine
import com.example.procesadorvozcomparation.domain.engines.LlmResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

/**
 * LLM engine backed by the OpenAI Chat Completions API (gpt-4o-mini).
 *
 * Message construction:
 *   1. system  — [systemPrompt] (persona + TTS voice rules)
 *   2. user/assistant — [history] turns in chronological order
 *   3. user    — [userMessage] (current utterance)
 *
 * API key: set OPENAI_API_KEY in local.properties.
 */
class OpenAiLlmEngine(private val api: OpenAiApi) : LlmEngine {

    override fun sendMessage(
        systemPrompt: String,
        history: List<ChatTurn>,
        userMessage: String,
    ): Flow<LlmResult> = flow {
        val startTime = System.currentTimeMillis()
        Log.d(TAG, "Sending to OpenAI | history=${history.size} turns | \"${userMessage.take(60)}\"")

        val messages = buildList {
            add(ChatMessage(role = "system", content = systemPrompt))
            history.forEach { turn ->
                // Domain uses "assistant"; OpenAI also uses "assistant" — no mapping needed.
                add(ChatMessage(role = turn.role, content = turn.content))
            }
            add(ChatMessage(role = "user", content = userMessage))
        }

        try {
            val response = api.chatCompletion(
                ChatRequest(model = "gpt-4o-mini", messages = messages)
            )
            val text = response.choices.firstOrNull()?.message?.content.orEmpty()
            Log.d(TAG, "OpenAI response (${text.length} chars, ${System.currentTimeMillis() - startTime} ms)")
            emit(LlmResult.Complete(text, System.currentTimeMillis() - startTime))
        } catch (e: Exception) {
            Log.e(TAG, "OpenAI request failed", e)
            emit(LlmResult.Error(e.message ?: "OpenAI error", e))
        }
    }.flowOn(Dispatchers.IO)

    companion object {
        private const val TAG = "OpenAiLlmEngine"
    }
}
