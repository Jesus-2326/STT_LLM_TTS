# Reglas de Desarrollo Android para Claude Code (Benchmark IA App)

## 1. Arquitectura y Patrones
- Utiliza **Clean Architecture** y el patrón **MVVM** (Model-View-ViewModel).
- Implementa el **Patrón Estrategia (Strategy Pattern)** para los motores de IA. Todo debe depender de abstracciones (interfaces `SttEngine`, `LlmEngine`, `TtsEngine`), no de implementaciones concretas.
- Usa **Dagger Hilt** para la Inyección de Dependencias.
- Mantén la lógica de negocio completamente separada de la UI.

## 2. Tecnologías y Librerías Estándar
- **UI:** Exclusivamente Jetpack Compose. No uses XML.
- **Asincronía:** Usa Kotlin Coroutines y `StateFlow`/`SharedFlow` para manejar estados y eventos hacia la UI.
- **Red:** Usa `Retrofit` y `OkHttp` para las llamadas a las APIs en la nube (OpenAI, DeepSeek, Deepgram, Gemini).
- **Audio:** Usa el ecosistema nativo de Android (`AudioRecord`, `AudioTrack`) manejado a través de flujos (Flows).

## 3. Convenciones de Código (Kotlin)
- Escribe código Kotlin idiomático. Usa `sealed classes` o `sealed interfaces` para representar los estados de la UI (Ej. `UiState.Loading`, `UiState.Success`, `UiState.Error`).
- Nombres descriptivos en inglés para variables y funciones (ej. `startRecording()`, `SttResult`).
- Documenta las interfaces y las funciones complejas.

## 4. Gestión de Secretos (API Keys)
- Nunca pongas API Keys en texto plano dentro del código fuente subido a repositorios.
- Las API Keys se leerán desde `BuildConfig` o un archivo de dependencias inyectado específico para esta demo.

## 5. Regla de Oro
- **No asumas, pregunta:** Si necesitas elegir entre dos enfoques técnicos (ej. cómo procesar el buffer de audio), explica las opciones brevemente antes de escribir cientos de líneas de código. Escribe código modular e iterativo.
