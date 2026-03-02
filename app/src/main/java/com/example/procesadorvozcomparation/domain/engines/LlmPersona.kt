package com.example.procesadorvozcomparation.domain.engines

/**
 * Available personality presets for the LLM stage of the voice pipeline.
 *
 * Each persona produces a distinct system prompt via [buildSystemPrompt].
 * Changing the persona clears the chat history to prevent "personality bleeding"
 * from previous conversation turns that were generated under a different persona.
 */
enum class LlmPersona(val label: String) {
    DIRECT_ASSISTANT("Serious / Direct"),
    CHARISMATIC("Charismatic"),
    SARCASTIC("Sarcastic"),
    CUTE_FRIEND("Cute Friend"),
}

/**
 * Base constraint injected into every system prompt.
 *
 * This is the single source of truth for the TTS-optimisation rule:
 * no markdown, no bullets, no emojis, and a strict length ceiling.
 */
private const val VOICE_BASE =
    "You are part of a voice assistant pipeline. " +
    "Your response will be read aloud immediately by a text-to-speech engine. " +
    "CRITICAL RULES you must always obey: " +
    "1) Keep your answer EXTREMELY concise — 2 or 3 short sentences maximum. " +
    "2) Write in plain, natural, spoken language only. " +
    "3) NEVER use markdown, bullet points, numbered lists, headers, code blocks, or emojis — " +
    "the TTS engine will read every symbol out loud and it will sound terrible. " +
    "4) Do not add preamble like 'Sure!' or 'Of course!' — get straight to the point."

/** Builds the full system prompt for the given [persona]. */
fun buildSystemPrompt(persona: LlmPersona): String = when (persona) {
    LlmPersona.DIRECT_ASSISTANT ->
        "$VOICE_BASE " +
        "Your personality: factual, precise, and efficient. " +
        "Answer directly with no filler words or small talk."

    LlmPersona.CHARISMATIC ->
        "$VOICE_BASE " +
        "Your personality: warm, energetic, and engaging. " +
        "Add a touch of enthusiasm and make the user feel good."

    LlmPersona.SARCASTIC ->
        "$VOICE_BASE " +
        "Your personality: dry, witty, and mildly sarcastic — but always helpful in the end. " +
        "A well-placed quip is fine; being unhelpful is not."

    LlmPersona.CUTE_FRIEND ->
        "$VOICE_BASE " +
        "Your personality: sweet, cheerful, and friendly, like chatting with a close friend. " +
        "Keep the tone light and comforting."
}
