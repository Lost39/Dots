# Dots

An open-source, bring-your-own-key Android AI chat client built with Kotlin and Jetpack Compose.

Dots connects directly from your device to any OpenAI-compatible API endpoint (OpenAI, OpenRouter, Groq, Ollama, or self-hosted gateways) without external proxy servers. API keys are encrypted at rest using Android Keystore (AES-GCM), and chat history is stored locally with Room.

The MCP tab lets you save remote Streamable HTTP servers, connect to them, and inspect discovered tools. Optional bearer tokens are encrypted at rest with Android Keystore.

The Host tab can install and manage the upstream [FreeLLMAPI](https://github.com/tashfeenahmed/freellmapi) development server through a fixed set of Termux actions. FreeLLMAPI itself runs as a Termux process, not inside the APK; its dashboard is available at `http://127.0.0.1:5173` and its API at `http://127.0.0.1:3001/v1`. Install Termux from F-Droid, enable `allow-external-apps=true`, and grant Dots Termux's Run Command permission. “Always allow” only skips Dots' confirmation for these fixed buttons and does not enable arbitrary agent shell commands. FreeLLMAPI's Android/Termux path is experimental and community-supported.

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

### GitHub Actions APK
The Android workflow runs unit tests and builds an installable debug APK on pushes and pull requests. Pushing a version tag such as `v0.1.0` also publishes that APK as a GitHub Release asset. Release APKs are debug-signed for testing; a production/Play Store release requires a separately configured signing key.

### Install on Device / Emulator
```bash
./gradlew installDebug
```

## License
Licensed under the [Apache License, Version 2.0](LICENSE).
