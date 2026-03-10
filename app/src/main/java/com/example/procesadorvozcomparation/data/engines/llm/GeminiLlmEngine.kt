package com.example.procesadorvozcomparation.data.engines.llm

import android.util.Log
import com.example.procesadorvozcomparation.data.network.llm.GeminiApi
import com.example.procesadorvozcomparation.data.network.llm.GeminiContent
import com.example.procesadorvozcomparation.data.network.llm.GeminiPart
import com.example.procesadorvozcomparation.data.network.llm.GeminiRequest
import com.example.procesadorvozcomparation.data.network.llm.GeminiResponse
import com.example.procesadorvozcomparation.domain.engines.ChatTurn
import com.example.procesadorvozcomparation.domain.engines.LlmEngine
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import retrofit2.HttpException

/**
 * LLM engine backed by the Google Gemini `streamGenerateContent` REST endpoint.
 *
 * The streaming response is a JSON array:
 *   [ { GeminiResponse }, { GeminiResponse }, ... ]
 *
 * Because chunks may span multiple lines, this engine uses brace-counting to
 * accumulate characters until a complete top-level JSON object `{...}` is detected,
 * then parses it as a [GeminiResponse] and emits the contained text.
 *
 * Key differences from OpenAI/DeepSeek:
 * - Auth is via `?key=` query parameter (not a Bearer header).
 * - System prompt uses the `system_instruction` field (not a message turn).
 * - History role: "assistant" → "model" per Gemini's convention.
 */
class GeminiLlmEngine(
    private val api: GeminiApi,
    private val apiKey: String,
) : LlmEngine {

    override fun sendMessage(
        systemPrompt: String,
        history: List<ChatTurn>,
        userMessage: String,
    ): Flow<String> = flow {
        Log.d(TAG, "Sending to Gemini | history=${history.size} turns | \"${userMessage.take(60)}\"")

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
                role  = "user",
            ),
            contents = contents,
        )

        val responseBody = try {
            api.streamGenerateContent(apiKey = apiKey, request = request)
        } catch (e: HttpException) {
            val errorBody = e.response()?.errorBody()?.string() ?: e.message()
            val msg = "Gemini HTTP ${e.code()}: $errorBody"
            Log.e(TAG, msg)
            throw Exception(msg)
        }

        responseBody.use { body ->
            val source = body.source()
            var braceDepth = 0
            val jsonBuffer = StringBuilder()

            while (!source.exhausted()) {
                val line = source.readUtf8Line() ?: break
                for (c in line) {
                    when (c) {
                        '{' -> {
                            braceDepth++
                            jsonBuffer.append(c)
                        }
                        '}' -> {
                            braceDepth--
                            jsonBuffer.append(c)
                            if (braceDepth == 0 && jsonBuffer.isNotEmpty()) {
                                val json = jsonBuffer.toString()
                                jsonBuffer.clear()
                                try {
                                    val chunk = gson.fromJson(json, GeminiResponse::class.java)
                                    val text = chunk.candidates.firstOrNull()
                                        ?.content?.parts?.joinToString("") { it.text }
                                    if (!text.isNullOrEmpty()) emit(text)
                                } catch (e: Exception) {
                                    Log.w(TAG, "Gemini chunk parse error: ${e.message}")
                                }
                            }
                        }
                        else -> if (braceDepth > 0) jsonBuffer.append(c)
                    }
                }
            }
        }
        Log.d(TAG, "Gemini stream complete")
    }.flowOn(Dispatchers.IO)

    companion object {
        private const val TAG = "GeminiLlmEngine"
        private val gson = Gson()
    }
}
