# SDK de Voz Modular con IA

Un módulo Android reutilizable que encapsula un pipeline completo de voz con IA:
**Speech-to-Text → Large Language Model → Text-to-Speech**.

La arquitectura plug-and-play permite intercambiar cualquier motor en tiempo de diseño sin cambiar el código de la aplicación. Todos los motores implementan interfaces comunes (`SttEngine`, `LlmEngine`, `TtsEngine`), por lo que pasar de Groq a OpenAI, o de ElevenLabs a Google Cloud TTS, es cuestión de cambiar una línea.

---

## Índice

1. [Instalación](#instalación)
2. [Configuración de API Keys](#configuración-de-api-keys)
3. [Motores disponibles](#motores-disponibles)
4. [Uso básico con `ProcesadorVozCore`](#uso-básico-con-procesadorvozcore)
5. [Configuraciones para casos de uso reales](#configuraciones-para-casos-de-uso-reales)
6. [Referencia de interfaces](#referencia-de-interfaces)

---

## Instalación

### 1. Añadir el módulo al proyecto

Copia el directorio `sdk-voz/` a la raíz de tu proyecto Android y registra el módulo en `settings.gradle.kts`:

```kotlin
// settings.gradle.kts
include(":app")
include(":sdk-voz")
```

### 2. Declarar la dependencia en tu módulo de app

```kotlin
// app/build.gradle.kts
dependencies {
    implementation(project(":sdk-voz"))
}
```

### 3. Dependencias transitivas requeridas

El SDK necesita las siguientes librerías en el módulo consumidor (o puedes confiar en que ya están como `api` si las expones). Si no están presentes, añádelas:

```kotlin
// En gradle/libs.versions.toml
[versions]
retrofit        = "2.11.0"
okhttp          = "4.12.0"
coroutines      = "1.8.1"

[libraries]
retrofit                   = { module = "com.squareup.retrofit2:retrofit",                  version.ref = "retrofit" }
retrofit-converter-gson    = { module = "com.squareup.retrofit2:converter-gson",            version.ref = "retrofit" }
okhttp                     = { module = "com.squareup.okhttp3:okhttp",                      version.ref = "okhttp"   }
okhttp-logging-interceptor = { module = "com.squareup.okhttp3:logging-interceptor",        version.ref = "okhttp"   }
kotlinx-coroutines-android = { module = "org.jetbrains.kotlinx:kotlinx-coroutines-android", version.ref = "coroutines" }
```

### 4. Permisos en AndroidManifest.xml

```xml
<uses-permission android:name="android.permission.RECORD_AUDIO" />
<uses-permission android:name="android.permission.INTERNET" />
```

---

## Configuración de API Keys

El SDK no incluye ninguna API key. El código que instancia los motores es responsabilidad de la aplicación consumidora, que debe inyectar las claves en tiempo de construcción.

**Patrón recomendado:** leer las claves desde `local.properties` (nunca subas este archivo a Git) e inyectarlas con `BuildConfig`.

```properties
# local.properties  ← añadir a .gitignore
OPENAI_API_KEY=sk-...
DEEPSEEK_API_KEY=sk-...
GEMINI_API_KEY=AIza...
GROQ_API_KEY=gsk_...
DEEPGRAM_API_KEY=...
GOOGLE_CLOUD_API_KEY=AIza...
ELEVENLABS_API_KEY=...
```

```kotlin
// app/build.gradle.kts — dentro de defaultConfig {}
val localProps = java.util.Properties().also { props ->
    rootProject.file("local.properties").takeIf { it.exists() }
        ?.let { props.load(java.io.FileInputStream(it)) }
}
buildConfigField("String", "OPENAI_API_KEY",       "\"${localProps["OPENAI_API_KEY"] ?: ""}\"")
buildConfigField("String", "GROQ_API_KEY",         "\"${localProps["GROQ_API_KEY"] ?: ""}\"")
buildConfigField("String", "GEMINI_API_KEY",       "\"${localProps["GEMINI_API_KEY"] ?: ""}\"")
buildConfigField("String", "DEEPGRAM_API_KEY",     "\"${localProps["DEEPGRAM_API_KEY"] ?: ""}\"")
buildConfigField("String", "ELEVENLABS_API_KEY",   "\"${localProps["ELEVENLABS_API_KEY"] ?: ""}\"")
buildConfigField("String", "GOOGLE_CLOUD_API_KEY", "\"${localProps["GOOGLE_CLOUD_API_KEY"] ?: ""}\"")
```

---

## Motores disponibles

### STT (Speech-to-Text) — cloud

| Clase | Proveedor | Protocolo | Notas |
|---|---|---|---|
| `OpenAiCloudSttEngine` | OpenAI Whisper API | HTTP (batch) | Acumula audio hasta 30 s; envía WAV |
| `DeepgramCloudSttEngine` | Deepgram | WebSocket (streaming) | Resultados parciales en tiempo real |

### LLM (Large Language Model)

| Clase | Proveedor | Modelo por defecto |
|---|---|---|
| `OpenAiLlmEngine` | OpenAI | `gpt-4o-mini` |
| `DeepSeekLlmEngine` | DeepSeek | `deepseek-chat` |
| `GeminiLlmEngine` | Google Gemini | `gemini-1.5-flash` |
| `GroqLlmEngine` | Groq | `llama-3.1-8b-instant` |

Todos los motores LLM emiten tokens vía SSE streaming (`Flow<String>`).

### TTS (Text-to-Speech)

| Clase | Proveedor | Voz por defecto | Formato |
|---|---|---|---|
| `OpenAiTtsEngine` | OpenAI | `nova` | MP3 |
| `GoogleTtsEngine` | Google Cloud TTS | `es-ES-Journey-D` | MP3 (Base64) |
| `DeepgramTtsEngine` | Deepgram Aura | `aura-2-estrella-es` | MP3 stream |
| `ElevenLabsTtsEngine` | ElevenLabs | `Bella` (multilingual v2) | MP3 stream |

Todos los motores TTS implementan una cola interna con `Channel.UNLIMITED`; la síntesis y reproducción son secuenciales y no bloqueantes para el hilo llamador.

---

## Uso básico con `ProcesadorVozCore`

`ProcesadorVozCore` es la fachada de alto nivel del SDK. Recibe un motor de cada tipo y expone tres funciones para cubrir el ciclo completo de una interacción por voz.

### Instanciación manual (sin DI)

```kotlin
import com.example.sdk_voz.ProcesadorVozCore
import com.example.sdk_voz.data.engines.llm.GroqLlmEngine
import com.example.sdk_voz.data.engines.stt.DeepgramCloudSttEngine
import com.example.sdk_voz.data.engines.tts.ElevenLabsTtsEngine
import com.example.sdk_voz.data.network.llm.GroqApi
import com.example.sdk_voz.data.network.tts.ElevenLabsApi
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

// 1. Cliente HTTP base
val httpClient = OkHttpClient.Builder().build()

// 2. Motor STT
val sttEngine = DeepgramCloudSttEngine(
    httpClient = httpClient,
    apiKey     = BuildConfig.DEEPGRAM_API_KEY,
)

// 3. Motor LLM
val groqApi: GroqApi = Retrofit.Builder()
    .baseUrl("https://api.groq.com/openai/")
    .client(httpClient.newBuilder()
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder()
                .header("Authorization", "Bearer ${BuildConfig.GROQ_API_KEY}")
                .build())
        }.build())
    .addConverterFactory(GsonConverterFactory.create())
    .build()
    .create(GroqApi::class.java)

val llmEngine = GroqLlmEngine(groqApi)

// 4. Motor TTS
val elevenLabsApi: ElevenLabsApi = Retrofit.Builder()
    .baseUrl("https://api.elevenlabs.io/")
    .client(httpClient.newBuilder()
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder()
                .header("xi-api-key", BuildConfig.ELEVENLABS_API_KEY)
                .build())
        }.build())
    .addConverterFactory(GsonConverterFactory.create())
    .build()
    .create(ElevenLabsApi::class.java)

val ttsEngine = ElevenLabsTtsEngine(
    api     = elevenLabsApi,
    context = applicationContext,
)

// 5. Fachada
val core = ProcesadorVozCore(
    sttEngine = sttEngine,
    llmEngine = llmEngine,
    ttsEngine = ttsEngine,
)
```

### Funciones principales

#### `escucharYProcesar` — transcribir audio

Suspende hasta recibir la primera transcripción final del motor STT.

```kotlin
// audioStream: Flow<ShortArray> — PCM 16 kHz mono capturado desde AudioRecorder
viewModelScope.launch {
    val transcripcion: String = core.escucharYProcesar(audioStream)
    println("Usuario dijo: $transcripcion")
}
```

#### `pensar` — consultar al LLM

Devuelve un `Flow<String>` de tokens; puedes acumularlos, mostrarlos en la UI o redirigirlos al TTS conforme llegan.

```kotlin
viewModelScope.launch {
    val respuestaCompleta = StringBuilder()

    core.pensar(texto = transcripcion, systemPrompt = "Responde en español, máximo 2 frases.")
        .collect { token ->
            respuestaCompleta.append(token)
            // Actualizar UI en tiempo real...
        }

    println("LLM respondió: $respuestaCompleta")
}
```

#### `hablar` — reproducir voz

Encola el texto para síntesis y reproducción. Retorna inmediatamente; el audio se reproduce en segundo plano.

```kotlin
core.hablar("Hola, soy tu asistente. ¿En qué te puedo ayudar?")
```

### Pipeline completo en una sola función

```kotlin
viewModelScope.launch {
    // 1. Escuchar
    val texto = core.escucharYProcesar(audioStream)

    // 2. Pensar y acumular respuesta
    val respuesta = StringBuilder()
    core.pensar(texto).collect { token -> respuesta.append(token) }

    // 3. Hablar
    core.hablar(respuesta.toString())
}
```

---

## Configuraciones para casos de uso reales

### Configuración A — Robot Temi: Agente de IA de Hipervelocidad

**Objetivo:** Minimizar la latencia end-to-end en un robot de servicio al cliente.
**Stack:** Deepgram STT (WebSocket en tiempo real) + Groq LLM (inferencia en hardware especializado) + Deepgram TTS (stream directo sin decodificación).

```kotlin
// Deepgram STT — resultados parciales inmediatos vía WebSocket
val sttEngine = DeepgramCloudSttEngine(
    httpClient = httpClient,
    apiKey     = BuildConfig.DEEPGRAM_API_KEY,
)

// Groq LLM — latencia sub-segundo gracias a LPU (Language Processing Unit)
val llmEngine = GroqLlmEngine(
    api = Retrofit.Builder()
        .baseUrl("https://api.groq.com/openai/")
        .client(httpClient.newBuilder()
            .addInterceptor { chain ->
                chain.proceed(chain.request().newBuilder()
                    .header("Authorization", "Bearer ${BuildConfig.GROQ_API_KEY}")
                    .build())
            }.build())
        .addConverterFactory(GsonConverterFactory.create())
        .build()
        .create(GroqApi::class.java)
)

// Deepgram TTS Aura — audio en streaming sin Base64, mínima latencia
val ttsEngine = DeepgramTtsEngine(
    api = Retrofit.Builder()
        .baseUrl("https://api.deepgram.com/")
        .client(httpClient.newBuilder()
            .addInterceptor { chain ->
                chain.proceed(chain.request().newBuilder()
                    .header("Authorization", "Token ${BuildConfig.DEEPGRAM_API_KEY}")
                    .build())
            }.build())
        .addConverterFactory(GsonConverterFactory.create())
        .build()
        .create(DeepgramTtsApi::class.java),
    context = applicationContext,
)

val coreRobot = ProcesadorVozCore(sttEngine, llmEngine, ttsEngine)
```

---

### Configuración B — Estante Retail Inteligente: Interacción Natural y Expresiva

**Objetivo:** Máxima calidad de voz y respuestas elaboradas para un punto de venta interactivo.
**Stack:** OpenAI Whisper STT (precisión superior en entornos ruidosos) + Gemini LLM (contexto largo, respuestas detalladas) + ElevenLabs TTS (voz hiperrealista con emoción).

```kotlin
// OpenAI Whisper STT — mayor precisión en ambientes con ruido de fondo
val sttEngine = OpenAiCloudSttEngine(
    httpClient = httpClient,
    apiKey     = BuildConfig.OPENAI_API_KEY,
)

// Gemini 1.5 Flash LLM — ventana de contexto larga, ideal para catálogos de productos
val geminiApi: GeminiApi = Retrofit.Builder()
    .baseUrl("https://generativelanguage.googleapis.com/")
    .client(httpClient)
    .addConverterFactory(GsonConverterFactory.create())
    .build()
    .create(GeminiApi::class.java)

val llmEngine = GeminiLlmEngine(
    api    = geminiApi,
    apiKey = BuildConfig.GEMINI_API_KEY,
)

// ElevenLabs TTS — voz multilingual con emoción y calidad de estudio
val ttsEngine = ElevenLabsTtsEngine(
    api = Retrofit.Builder()
        .baseUrl("https://api.elevenlabs.io/")
        .client(httpClient.newBuilder()
            .addInterceptor { chain ->
                chain.proceed(chain.request().newBuilder()
                    .header("xi-api-key", BuildConfig.ELEVENLABS_API_KEY)
                    .build())
            }.build())
        .addConverterFactory(GsonConverterFactory.create())
        .build()
        .create(ElevenLabsApi::class.java),
    context = applicationContext,
)

val coreRetail = ProcesadorVozCore(sttEngine, llmEngine, ttsEngine)
```

---

## Referencia de interfaces

### `SttEngine`

```kotlin
interface SttEngine {
    fun transcribe(audioStream: Flow<ShortArray>): Flow<SttResult>
}

sealed interface SttResult {
    data class Partial(val text: String)                          : SttResult
    data class Final(val text: String, val latencyMs: Long)       : SttResult
    data class Error(val message: String, val cause: Throwable?)  : SttResult
}
```

### `LlmEngine`

```kotlin
interface LlmEngine {
    fun sendMessage(
        systemPrompt: String,
        history: List<ChatTurn>,
        userMessage: String,
    ): Flow<String>  // tokens en streaming
}

data class ChatTurn(val role: String, val content: String)
// roles: "user" | "assistant"
```

### `TtsEngine`

```kotlin
interface TtsEngine {
    val isQueueActive: StateFlow<Boolean>
    val errors: SharedFlow<String>
    fun enqueue(text: String)
    fun cancelAndClearQueue()
}
```

### `ProcesadorVozCore`

```kotlin
class ProcesadorVozCore(
    private val sttEngine: SttEngine,
    private val llmEngine: LlmEngine,
    private val ttsEngine: TtsEngine,
) {
    suspend fun escucharYProcesar(audioStream: Flow<ShortArray>): String
    fun pensar(texto: String, systemPrompt: String = ""): Flow<String>
    fun hablar(texto: String)
}
```

---

> **Nota sobre audio de entrada:** `AudioRecorder` (`com.example.sdk_voz.data.audio.AudioRecorder`) captura PCM 16 kHz mono desde el micrófono del dispositivo y expone `startRecording(): Flow<ByteArray>`. Para convertir `ByteArray` a `ShortArray` antes de pasarlo a `SttEngine`, usa:
>
> ```kotlin
> audioRecorder.startRecording()
>     .map { bytes ->
>         ShortArray(bytes.size / 2) { i ->
>             ((bytes[i * 2 + 1].toInt() shl 8) or (bytes[i * 2].toInt() and 0xFF)).toShort()
>         }
>     }
> ```
