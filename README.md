# NEXORA — Local GPT-to-Chrome controller

NEXORA is an Android Accessibility Service that connects the official ChatGPT Android app to Google Chrome on the same phone. It uses no model API key, paid hosting, Apps Script, or external command relay.

## Architecture
- Reasoning/control surface: the official ChatGPT Android app (com.openai.chatgpt).
- Execution target: Google Chrome (com.android.chrome).
- Bridge: NEXORA Accessibility Service reads a GPT response containing a NEXORA_RESULT: command, executes the supported action in Chrome, captures Chrome accessibility text, and sends that state back into the same ChatGPT conversation as NEXORA_FEEDBACK:.
- GPT chooses the next action from the returned page state. One action is executed per GPT response.

## Setup
1. Install the NEXORA APK.
2. Open NEXORA and enable NEXORA GPT Chrome Bridge under Android Accessibility settings.
3. Return to NEXORA and tap Start GPT ↔ Chrome bridge.
4. NEXORA opens the official ChatGPT Android app and inserts the bridge protocol into the currently open conversation.
5. Give GPT a browser task in that conversation. Keep the phone unlocked while it operates.

## Command protocol
GPT emits one command per response, for example:
NEXORA_RESULT: {"id":"task-001","session":"<session-token-from-bridge-setup>","action":"open_url","value":"https://example.com"}

Supported actions: open_url, click_text, type_text, scroll (up/down), back, inspect.

After execution, NEXORA reports ACTION_STARTED and ACTION_SUCCESS/ACTION_FAILED locally, then attempts to send NEXORA_FEEDBACK with Chrome accessibility text. Feedback delivery is tracked separately and times out without an automatic resend. Commands must carry the random session token supplied during bridge setup. The service also persists processed command IDs across service restarts.

## Important limitations
- The GPT interface is currently the ChatGPT Android app; Chrome is the controlled browser. This avoids trying to read GPT output and operate a website in the same Chrome tab at once.
- Accessibility trees vary by app and website. Some pages, controls, custom canvases, and virtualized content may not expose usable text or clickable nodes.
- The phone must remain unlocked; Android may pause background accessibility activity or ChatGPT may change its UI.
- The bridge is a prototype and needs real-device testing. Automatic message submission may need adjustment for the installed ChatGPT app version.
- NEXORA conservatively blocks consequential click labels (including buy/order/checkout/cart/payment, post/send/submit, delete/share, transfer, booking and subscription terms), refuses password fields, strips the executable command marker from webpage text before returning it, and requires a per-session token. These are defense-in-depth safeguards, not a complete security boundary. Never use it for passwords, OTPs, banking credentials, or other sensitive data.
- This is not a direct ChatGPT platform API or official agent integration. It uses the ChatGPT app's visible accessibility interface.

## Legacy cloud relay
The old cloud/ Apps Script dashboard and RelayClient.kt are retained for reference only. They are not used by the new local GPT-to-Chrome path.
