# AK AI — by AK DEVELOP

AK AI is a private Android assistant prototype and installable web companion.

## Android app — version 0.2.0

The Android app currently provides:

- Amharic voice input using Android speech recognition (tap-to-talk).
- Local phone commands for YouTube, camera, flashlight, media volume, Wi-Fi settings, Bluetooth settings, and Android Settings.
- Gemini chat through the existing private Vercel endpoint at https://ak-ai-app.vercel.app/api/chat.
- Secure local storage of the private access code using Android Keystore AES-GCM encryption.
- No Gemini API key in the APK or public repository.
- No attempt to disable or bypass Android Pattern Lock.

The app asks for the same private access code used by the AK AI web app. Do not enter a Gemini API key in the Android app.

## Important Android limitations

This build uses tap-to-talk. It does not yet implement a continuous AK wake-word listener or register itself as Android's default digital assistant. Android controls microphone access, foreground services, lockscreen behavior, and assistant invocation. Wake-word behavior must be implemented against the target device's supported assistant/hotword APIs and tested on the itel A50; it must not be represented as guaranteed before that test.

A regular app cannot bypass a secure Pattern Lock. Phone commands that require an unlocked device remain subject to Android's lockscreen and permission rules. Wi-Fi and Bluetooth commands open Android settings panels rather than silently overriding protected system controls.

## Free-tier safeguards

The backend uses the gemini-3.5-flash-lite model and has no paid model fallback or paid tool integrations. Free-tier quotas can be limited or changed by Google. Keep Cloud Billing disabled on the Google project to prevent accidental paid usage. Gemini free-tier content may be used by Google to improve its products; do not send passwords, API keys, financial details, health information, or confidential data.

The app is only useful for Gemini chat when these server-side Vercel variables are configured:

- GEMINI_API_KEY
- AK_AI_ACCESS_CODE

Set secrets in Vercel Project Settings Environment Variables. Never put real values in this repository or a chat message. Redeploy after changing them.

## Build

A GitHub Actions workflow builds a debug APK on pushes to native-android-foundation and on manual dispatch. Download the ak-ai-debug-apk artifact from the Actions run. The debug APK is intended for personal testing, not Play Store distribution.

## Web app

The web app remains on main, with its Vercel API in api/chat.js. Chat history stays in the browser's local storage and is not synchronized with Supabase.
