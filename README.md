# Dots

An open-source, bring-your-own-key Android AI chat client built with Kotlin and Jetpack Compose.

Dots connects directly from your device to any OpenAI-compatible API endpoint (OpenAI, OpenRouter, Groq, Ollama, or self-hosted gateways) without external proxy servers. API keys are encrypted at rest using Android Keystore (AES-GCM), and chat history is stored locally with Room.

The MCP tab lets you save remote Streamable HTTP servers, connect to them, and inspect discovered tools. Optional bearer tokens are encrypted at rest with Android Keystore.

The Host tab can install and manage the upstream [FreeLLMAPI](https://github.com/tashfeenahmed/freellmapi) development server in Dots' embedded Linux runtime. On first setup, Dots downloads a SHA-256-verified custom-prefix Termux bootstrap, then installs Debian through `proot-distro`; Debian and NodeSource package repositories provide Node.js 22 and the other dependencies. No separate Termux app or `RUN_COMMAND` permission is required. The server dashboard is available at `http://127.0.0.1:5173` and its API at `http://127.0.0.1:3001/v1`. The Host tab also provides a user-operated Debian terminal. “Always allow” only skips Dots' confirmation for the fixed server buttons; terminal commands still require the user's direct input and tap.

The embedded bootstrap currently supports ARM64 (`aarch64`) only. It is built from [termux/termux-packages](https://github.com/termux/termux-packages) at the commit pinned in `.github/workflows/termux-runtime.yml`. Dispatch that workflow once to publish its runtime release assets before using first-run setup. Its source and notices are available from that project and the runtime release notes. The Debian environment uses Debian's package repositories.

## Build & Test

### Prerequisites
- Android SDK (API 36)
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
