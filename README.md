# Dots

An open-source, bring-your-own-key Android AI chat client built with Kotlin and Jetpack Compose.

Dots connects directly from your device to any OpenAI-compatible API endpoint (OpenAI, OpenRouter, Groq, Ollama, or self-hosted gateways) without external proxy servers. API keys are encrypted at rest using Android Keystore (AES-GCM), and chat history is stored locally with Room.

## Build & Test

### Prerequisites
- Android SDK (API 37.2)
- JDK 21 (or JDK 17+)

### Build Debug APK
```bash
./gradlew assembleDebug
```

### Run Unit Tests
```bash
./gradlew test
```

### Install on Device / Emulator
```bash
./gradlew installDebug
```

## License
Licensed under the [Apache License, Version 2.0](LICENSE).
