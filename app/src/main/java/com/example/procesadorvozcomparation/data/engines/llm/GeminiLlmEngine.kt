package com.example.procesadorvozcomparation.data.engines.llm

import android.util.Log
import com.example.procesadorvozcomparation.data.network.llm.GeminiApi
import com.example.procesadorvozcomparation.data.network.llm.GeminiContent
import com.example.procesadorvozcomparation.data.network.llm.GeminiPart
import com.example.procesadorvozcomparation.data.network.llm.GeminiRequest
import com.example.procesadorvozcomparation.domain.engines.ChatTurn
import com.example.procesadorvozcomparation.domain.engines.LlmEngine
import com.example.procesadorvozcomparation.domain.engines.LlmResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

/**
 * LLM engine backed by the Google Gemini REST API (gemini-1.5-flash).
 *
 * Key differences from OpenAI/DeepSeek:
 * - Auth is via `?key=` query parameter (not a Bearer header).
 * - The system prompt is sent as `system_instruction` (top-level field), NOT as
 *   a message turn — Gemini has a dedicated slot for it.
 * - History role names: Gemini uses `"model"` where OpenAI uses `"assistant"`;
 *   this engine maps the domain role accordingly.
 * - `contents` must alternate user/model — this is maintained by the ViewModel
 *   appending turns symmetrically after each successful exchange.
 *
 * API key: set GEMINI_API_KEY in local.properties.
 */
class GeminiLlmEngine(
    private val api: GeminiApi,
    private val apiKey: String,
) : LlmEngine {

    override fun sendMessage(
        systemPrompt: String,
        history: List<ChatTurn>,
        userMessage: String,
    ): Flow<LlmResult> = flow {
        val startTime = System.currentTimeMillis()
        Log.d(TAG, "Sending to Gemini | history=${history.size} turns | \"${userMessage.take(60)}\"")

        // Map domain role "assistant" → "model" (Gemini's expected role name).
        val contents = buildList {
            history.forEach { turn ->
                val geminiRole = if (turn.role == "assistant") "model" else "user"
                add(GeminiContent(parts = listOf(GeminiPart(turn.content)), role = geminiRole))
            }
            add(GeminiContent(parts = listOf(GeminiPart(userMessage)), role = "user"))
        }

        val request = GeminiRequest(
            systemInstruction = GeminiContent(
                parts = listOf(GeminiPart(systemPrompt)),
                // role is ignored for systemInstruction, but GeminiContent requires it.
                role  = "user",
            ),
            contents = contents,
        )

        try {
            val response = api.generateContent(apiKey = apiKey, request = request)
            val text = response.candidates
                .firstOrNull()?.content?.parts
                ?.joinToString("") { it.text }
                .orEmpty()
            Log.d(TAG, "Gemini response (${text.length} chars, ${System.currentTimeMillis() - startTime} ms)")
            emit(LlmResult.Complete(text, System.currentTimeMillis() - startTime))
        } catch (e: Exception) {
            Log.e(TAG, "Gemini request failed", e)
            emit(LlmResult.Error(e.message ?: "Gemini error", e))
        }
    }.flowOn(Dispatchers.IO)

    companion object {
        private const val TAG = "GeminiLlmEngine"
    }
}
