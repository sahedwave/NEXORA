# NEXORA

An experimental Android browser agent that uses the user's installed ChatGPT app as its reasoning interface. NEXORA reads browser accessibility text, sends it to ChatGPT through the ChatGPT app UI, reads a structured action plan, and performs basic browser actions through Android Accessibility.

## Architecture

- Reasoning: the user's existing, signed-in ChatGPT Android app (com.openai.chatgpt).
- Browser control: Android Accessibility Service; Chrome and Samsung Internet are supported targets.
- Bridge: UI automation between NEXORA and ChatGPT. No OpenAI API key, API billing, Ollama server, or paid hosting is used.
- Execution: opening URLs, clicking visible text, entering text, scrolling, and Back.
- Loop: up to 8 reasoning turns per task, with at most 5 browser actions per turn.

This is a UI automation workaround, not an official ChatGPT API or a direct connection to the current ChatGPT conversation. It uses the ChatGPT app's own interface. ChatGPT account access, plan limits, network access, and app UI availability still apply.

## Build an APK

The GitHub Actions workflow named Android Debug APK builds the app on every push and can also be started manually. Download app-debug.apk from the workflow run's Artifacts section.

## Install and configure

1. Install the APK on the Android phone.
2. Install and sign in to the official ChatGPT Android app.
3. Open NEXORA and enable its Accessibility Service in Android Settings.
4. Open Chrome and navigate to the page you want to operate.
5. Return to NEXORA, enter a clear task, and tap Start automatic ChatGPT task.
6. Keep the phone unlocked and do not manually switch apps while the agent is running.

## Important limitations

- ChatGPT's UI can change. If its composer, Send control, or response text is not exposed through Accessibility, the automation will stop.
- The agent reads accessibility text, not screenshots or visual coordinates. Some websites expose incomplete accessibility trees.
- Android may restrict app switching or background execution. Keep the screen on and the device unlocked.
- The ChatGPT app must be installed and signed in. The bridge does not attach to or continue the current ChatGPT conversation; it submits the task and page context through the app UI.
- This is experimental and has not been validated across all ChatGPT app versions or websites.

## Safety and privacy

NEXORA sends the current browser's readable page text and your task to the ChatGPT app. That text may include private information. Do not run it on pages showing passwords, OTPs, banking data, private messages, or other sensitive content.

The agent is instructed and locally guarded not to click final Publish, Post, Send, Submit, Delete, Pay, Purchase, Confirm, or Place order controls. It can prepare content but leaves irreversible final actions to you. Review the page before and after each run. Accessibility access is powerful; disable it when not using NEXORA.

## Development

- Android Gradle project
- Kotlin
- Android Gradle Plugin 8.7.3
- Kotlin 2.0.21
- JDK 17
