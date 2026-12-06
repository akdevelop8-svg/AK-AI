# AK AI — by AK DEVELOP

AK AI is a private Android assistant prototype and installable web companion.

## Android app — version 0.3.0 experimental voice service

- User-started foreground microphone service; it can continue after the Activity closes and with the screen locked while Android keeps the service alive.
- Experimental wake phrase: say "AK" / "Hey AK", wait for "አቤት!", then speak a command. You can also say "AK, open YouTube" in one phrase.
- Local voice actions: flashlight on/off, volume up/down/mute, battery/time, Back, Home, Recents, notifications, Quick Settings and lock screen.
- YouTube, Camera, Wi-Fi, Bluetooth and Android Settings are opened from a notification action that you tap; Android restricts direct background Activity launches.
- Natural language questions go to the existing private Gemini endpoint after the private access code has been saved.
- Stop listening from the persistent notification or say "stop listening".

## Required user setup

1. Open AK AI and tap "AK! background listening".
2. Grant microphone permission. Camera permission enables flashlight control. Notification permission lets the ongoing listening notification appear in the notification drawer.
3. For Back/Home/Recents/Quick Settings/Lock Screen, tap "Accessibility permission" and manually enable AK AI under Android Accessibility settings. This service only calls explicit global navigation actions; it does not read screen contents or perform arbitrary taps.
4. Keep the foreground notification visible while the microphone is active.

## Important limitations and privacy

This is an experimental wake-phrase loop based on Android SpeechRecognizer. Android says SpeechRecognizer is not intended for continuous recognition; it may send audio to a remote recognition service and consume battery and data. Language availability depends on the device's recognition provider. The app tries Amharic first and falls back to English if the recognizer reports that Amharic is unsupported. The wake phrase is not a hardware-level DSP hotword and is not guaranteed to survive all itel power-management behavior, force-stop, restart or reboot. Start it again from the app after a reboot or force-stop.

Android 14 requires a microphone foreground service to be started while the app is visible and RECORD_AUDIO permission is granted. This app starts it from the visible AK AI screen. Android restricts background Activity launches; voice requests for other apps and settings therefore create notifications for the user to tap. Some actions require unlocking the phone.

A normal app cannot bypass a secure Pattern Lock or grant itself protected system access. Protected controls and sensitive activities remain subject to Android permissions and explicit confirmation. The accessibility service does not retrieve screen text and does not bypass the lock screen.

The listening service may use notable battery and mobile data. Stop listening from its notification when not needed.

## Free tier and secrets

Gemini requests go through the existing private Vercel endpoint. No Gemini API key is stored in the APK. The backend has no paid model fallback. Keep Cloud Billing disabled on the Google project to avoid accidental paid usage. Free-tier limits can change; do not submit secrets or sensitive personal information.

Required server-side Vercel variables: GEMINI_API_KEY and AK_AI_ACCESS_CODE. Never commit their real values or send them in chat.

## Build

GitHub Actions builds a debug APK on pushes to native-android-foundation. Download the ak-ai-debug-apk artifact from the successful run. This APK is for personal testing, not Play Store distribution.
