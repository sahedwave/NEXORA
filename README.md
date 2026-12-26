# NEXORA — Android browser controller + Google Apps Script relay

NEXORA is an Android Accessibility-based browser controller with a Google Apps Script cloud command queue.

## Components
- cloud/Code.gs: authenticated polling API, one-at-a-time command queue with 30-second delivery leases, browser state and result storage.
- cloud/Dashboard.html: authenticated operator console.
- Android: command-line executor and two-second cloud polling client.
- Commands: open_url, click_text, type_text, scroll, back, inspect.

This is the phone execution and cloud relay layer. It does NOT yet give this ChatGPT conversation a direct callable connection to Apps Script. The dashboard is a manual operator surface; direct ChatGPT integration is a separate engineering task. The ChatGPT-side NEXORA_RESULT/NEXORA_FEEDBACK monitor is not included in this repository.

## Current implementation status
The Android cloud relay and manual operator console are implemented on this branch. The APK build and live phone-to-Apps-Script test still need verification. The same ChatGPT conversation cannot yet call this relay directly.

## Deploy Apps Script
1. Open https://script.google.com/ and create a project called NEXORA Cloud Relay.
2. Replace Code.gs with cloud/Code.gs.
3. Add an HTML file named Dashboard and paste cloud/Dashboard.html.
4. In Project Settings → Script Properties, add NEXORA_TOKEN with a long random secret (32+ characters). Never commit or share it.
5. Deploy → New deployment → Web app. Execute as Me; access Anyone.
6. Copy the deployed Web App URL ending in /exec.

The API checks the secret token. The dashboard also requires it. Rotate the token if exposed.

## Pair Android
1. Install NEXORA APK.
2. Enter Apps Script /exec URL and matching token.
3. Save connection, enable NEXORA Accessibility.
4. Open Chrome on a non-sensitive test page.
5. Tap Test cloud connection (or use the live listener after setup).

## Operator console
Open the deployment URL with ?view=dashboard appended. Enter the same token, start the Android live listener, then queue an inspect command or open_url https://example.com. Wait for command status to become complete.

## CLI
- open https://example.com
- click Login
- type hello
- scroll down
- back
- inspect

## Safety and limitations
The app blocks common final-action labels (Publish, Post, Send, Submit, Delete, Pay, Purchase, Confirm, Place order, Transfer, Share). This text-based guard is not comprehensive. Never use it with passwords, OTPs, banking information, private messages, or other sensitive content. Review actions manually.
Apps Script uses request/response polling rather than a persistent WebSocket. Android polls every two seconds and retries transient listener/relay errors with bounded backoff. A delivered command is made available again if it has not been acknowledged within 30 seconds; this is at-least-once delivery, so a command whose action succeeded but whose result upload failed may execute again. Apps Script quotas, Android battery management, and network conditions affect availability. Keep the phone unlocked during tests.
