# NEXORA — Local Android browser controller

NEXORA is an Android Accessibility-based browser controller. It can execute browser actions from fresh commands displayed by the native ChatGPT Android app.

## Direct ChatGPT command listener

The Android accessibility service watches the **ChatGPT Android app** for fresh assistant messages beginning with `NEXORA_RESULT:`. This is a local accessibility bridge. It does not use Google Apps Script, a cloud relay, a pairing token, or an external command server.

1. Install the NEXORA APK.
2. Enable **NEXORA Browser Control** under Android Accessibility settings.
3. Open NEXORA and tap **Start ChatGPT listener**.
4. Switch to the ChatGPT Android app. The first visible conversation scan is a baseline; old commands are ignored.
5. Ask ChatGPT to perform a browser task. A newly displayed `NEXORA_RESULT:` command is parsed and executed in Chrome.
6. NEXORA switches back to ChatGPT and attempts to enter/send `NEXORA_FEEDBACK:` automatically. If automatic entry fails, the diagnostic is saved in NEXORA's status.

Use **Stop ChatGPT listener** to stop monitoring. Use **Reset ChatGPT session** before using a different conversation. The listener pins the first accepted session and rejects mismatches.

Supported direct actions: `open_url`, `click_text`, `type_text`, `press_enter` (Android 11+), `scroll`, `back`, and `inspect`. `open_url` accepts full HTTPS URLs, including paths, query parameters, and fragments, while rejecting embedded credentials and non-standard ports. Chrome launch acceptance is reported separately from page-load verification; NEXORA cannot independently guarantee that a remote page finished loading. Consequential click labels are blocked.

**Important limitations:** this listener targets the native ChatGPT Android package (`com.openai.chatgpt`), not ChatGPT in Chrome. It requires the phone to remain unlocked and NEXORA Accessibility to remain enabled. Android/ChatGPT accessibility-tree changes can affect message detection and feedback entry; verify on-device before relying on it. Arm the listener before requesting a command so the baseline is established before the assistant responds. Accessibility access can expose visible ChatGPT content to NEXORA; enable it only if you are comfortable granting that access.

## Manual browser commands

The NEXORA screen also supports these local commands:
- `open https://example.com`
- `click Login`
- `type hello`
- `scroll down`
- `back`
- `inspect`

## Safety and limitations

The app blocks common consequential click labels (Publish, Post, Send, Submit, Delete, Pay, Purchase, Confirm, Place order, Transfer, Share). This text-based guard is not comprehensive. Never use it with passwords, OTPs, banking information, private messages, or other sensitive content. Review actions manually.

### ChatGPT listener lifecycle

- The ChatGPT bridge is explicitly armed from the NEXORA screen and remains armed across Android AccessibilityService recreation.
- On service reconnection, the bridge starts a new screen baseline before accepting commands. Existing visible command blocks are not replayed.
- While armed, it polls the active accessibility window once per second as well as responding to ChatGPT accessibility events. This covers coalesced or missed events and delayed assistant rendering.
- Stop clears the persisted armed state. Android service destruction does not count as a user stop; a replacement service may resume the bridge.
- Commands are serialized and deduplicated by command ID. If Android kills the process while a command is executing, that command is not automatically replayed; this intentionally avoids accidentally repeating a browser action.
- Stopping prevents queued commands and feedback from starting. An accessibility action already in progress may not be cancellable by Android.
- The bridge only scans while the native ChatGPT app is the active accessibility window. Keep ChatGPT open after arming so the baseline can be captured; switch to Chrome only as part of command execution.
