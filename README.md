# NEXORA

**A local-first Android AI browser operator.** NEXORA connects an on-device Ollama model to Android's Accessibility Service so it can inspect and operate the user's existing browser, with user-visible action previews and approval.

## Current target

- Android phone; existing Chrome app and its logged-in session remain on-device.
- Local Ollama server: `http://127.0.0.1:11434`
- Suggested model: `qwen3:0.6b` (small and limited; larger models may be more capable if the phone can run them).
- No hosted model API, paid hosting, or cloud browser is required.

## Build an APK

The GitHub Actions workflow **Android Debug APK** builds the app on every push and can also be started manually. Download `app-debug.apk` from the workflow run's Artifacts section.

## Install and configure

1. Install the APK on the Android phone.
2. Open NEXORA and enable its Accessibility Service in Android Settings when prompted.
3. In Termux, keep Ollama running: `ollama serve`.
4. Confirm the model exists: `ollama list` (install with `ollama pull qwen3:0.6b` if needed).
5. In NEXORA, set the Ollama URL to `http://127.0.0.1:11434` and model to `qwen3:0.6b`.
6. Open Chrome and return to NEXORA. Enter a task, generate a plan, review it, then approve execution.

## Safety

NEXORA is an experimental prototype. Review every generated action before execution. Do not use it for payments, financial transactions, account recovery, security settings, or other sensitive actions. Never give the model passwords, OTPs, payment details, or other secrets. Accessibility access is powerful and should only be enabled for software you trust.

## Current implementation

The first version provides local Ollama chat-based action planning, an Accessibility Service for reading the active window and performing basic browser actions, and a manual approval step before running a generated plan. It is not a general-purpose autonomous agent yet; websites may expose incomplete accessibility information and small local models can generate invalid plans.

## Development

- Android Gradle project
- Kotlin
- Android Gradle Plugin 8.7.3
- Kotlin 2.0.21
- JDK 17
