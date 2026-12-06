package com.akdevelop.akai

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class AkVoiceService : Service() {
    companion object {
        const val ACTION_START = "com.akdevelop.akai.action.START_VOICE"
        const val ACTION_STOP = "com.akdevelop.akai.action.STOP_VOICE"
        private const val CHANNEL_ID = "ak_ai_voice_listener"
        private const val ACTION_CHANNEL_ID = "ak_ai_voice_actions"
        private const val NOTIFICATION_ID = 7101
        private const val ACTION_NOTIFICATION_ID = 7102
        private const val API_URL = "https://ak-ai-app.vercel.app/api/chat"
        private const val PREFS = "ak_ai_private_settings"
        private const val KEY_ALIAS = "AK_AI_ACCESS_CODE_KEY"
    }

    private val handler = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var running = false
    private var speaking = false
    private var waitingForCommand = false
    private var amharicTts = false
    private var restartQueued = false
    private var requestNumber = 0
    private var armedUntil = 0L
    private var consecutiveNoMatches = 0
    private var speechLanguage = "am-ET"

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
        tts = TextToSpeech(this) { result ->
            if (result == TextToSpeech.SUCCESS) {
                val am = Locale("am", "ET")
                val available = tts?.isLanguageAvailable(am) ?: TextToSpeech.LANG_NOT_SUPPORTED
                amharicTts = available >= TextToSpeech.LANG_AVAILABLE
                tts?.language = if (amharicTts) am else Locale.US
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) {
                        handler.post {
                            speaking = false
                            scheduleListening(650)
                        }
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        handler.post { speaking = false; scheduleListening(900) }
                    }
                    override fun onError(utteranceId: String?, errorCode: Int) {
                        handler.post { speaking = false; scheduleListening(900) }
                    }
                })
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopListeningAndSelf()
            return START_NOT_STICKY
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            val notification = buildListeningNotification("እየተዘጋጀሁ ነው...")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (error: Exception) {
            stopSelf()
            return START_NOT_STICKY
        }
        running = true
        updateListeningNotification("AK! ብለህ ጥራኝ።")
        scheduleListening(900)
        return START_STICKY
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel(
                CHANNEL_ID, "AK AI voice listener", NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows when AK AI is listening for its wake phrase."
                setShowBadge(false)
            })
            manager.createNotificationChannel(NotificationChannel(
                ACTION_CHANNEL_ID, "AK AI voice actions", NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Tap to complete phone actions requested by voice."
            })
        }
    }

    private fun openAppPendingIntent(): PendingIntent {
        val open = Intent(this, MainActivity::class.java).addFlags(
            Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        )
        return PendingIntent.getActivity(this, 7101, open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun stopServicePendingIntent(): PendingIntent {
        val stop = Intent(this, AkVoiceService::class.java).setAction(ACTION_STOP)
        return PendingIntent.getService(this, 7102, stop,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun buildListeningNotification(message: String): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("AK AI • የድምፅ ማዳመጥ በርቷል")
            .setContentText(message)
            .setContentIntent(openAppPendingIntent())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_SERVICE)
            .addAction(android.R.drawable.ic_media_pause, "ማዳመጥ አቁም", stopServicePendingIntent())
            .build()
    }

    private fun updateListeningNotification(message: String) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildListeningNotification(message))
    }

    private fun scheduleListening(delayMs: Long) {
        if (!running || speaking || restartQueued) return
        restartQueued = true
        handler.postDelayed({
            restartQueued = false
            startListening()
        }, delayMs)
    }

    private fun startListening() {
        if (!running || speaking || speechRecognizer != null) return
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            updateListeningNotification("የAndroid የድምፅ አገልግሎት አልተገኘም።")
            handler.postDelayed({ startListening() }, 5000)
            return
        }
        try {
            val recognizer = SpeechRecognizer.createSpeechRecognizer(this)
            speechRecognizer = recognizer
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: android.os.Bundle?) {
                    updateListeningNotification(if (waitingForCommand) "አቤት! ትዕዛዝህን እየጠበቅኩ ነው።" else "AK! ብለህ ጥራኝ።")
                }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onError(error: Int) {
                    destroyRecognizer()
                    if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                        updateListeningNotification("የማይክሮፎን ፈቃድ የለም። AK AIን ክፈት።")
                        return
                    }
                    if (error == SpeechRecognizer.ERROR_NO_MATCH) {
                        consecutiveNoMatches += 1
                        if (speechLanguage != "en-US" && consecutiveNoMatches >= 3) {
                            speechLanguage = "en-US"
                            consecutiveNoMatches = 0
                            updateListeningNotification("የአማርኛ ንግግር 3 ጊዜ አልተለየም፤ English የAK! ጥሪን እየሞከርኩ ነው።")
                            scheduleListening(900)
                            return
                        }
                    }
                    if (error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                        error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE) {
                        if (speechLanguage != "en-US") {
                            speechLanguage = "en-US"
                            updateListeningNotification("am-ET አልተደገፈም፤ English ለመሞከር ተቀይሯል።")
                            scheduleListening(1000)
                        } else {
                            updateListeningNotification("የድምፅ ቋንቋ አልተደገፈም።")
                            handler.postDelayed({ startListening() }, 10000)
                        }
                        return
                    }
                    scheduleListening(if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) 1800 else 900)
                }
                override fun onResults(results: android.os.Bundle?) {
                    val transcript = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    destroyRecognizer()
                    if (transcript.isNotBlank()) {\n                        consecutiveNoMatches = 0\n                        processTranscript(transcript)\n                    } else scheduleListening(500)
                }
                override fun onPartialResults(partialResults: android.os.Bundle?) {}
                override fun onEvent(eventType: Int, params: android.os.Bundle?) {}
            })
            val request = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, speechLanguage)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, speechLanguage)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 700L)
            }
            recognizer.startListening(request)
        } catch (error: Exception) {
            destroyRecognizer()
            updateListeningNotification("ድምፅን ማስነሳት አልተቻለም።")
            scheduleListening(2000)
        }
    }

    private fun destroyRecognizer() {
        runCatching { speechRecognizer?.cancel() }
        runCatching { speechRecognizer?.destroy() }
        speechRecognizer = null
    }

    private fun cleanTranscript(value: String): String = value.lowercase(Locale.ROOT)
        .replace(Regex("[,!?;:.،።]+"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

    private fun processTranscript(raw: String) {
        val heard = cleanTranscript(raw)
        // Match longer wake phrases first so "hey AK AI" is not parsed as command "AI".\n        val wakePhrases = listOf("hey ak ai", "okay ak ai", "ok ak ai", "hey a k", "okay a k", "ok a k", "hey ak", "okay ak", "ok ak", "ak ai", "a k", "ak", "ኤ ኬ", "ኤኬ")
        var command: String? = null
        for (phrase in wakePhrases) {
            if (heard == phrase) { command = ""; break }
            if (heard.startsWith("$phrase ")) { command = heard.removePrefix(phrase).trim(); break }
        }
        if (command != null) {
            waitingForCommand = true
            armedUntil = SystemClock.elapsedRealtime() + 9000L
            if (command.isBlank()) {
                speakAndResume("አቤት!")
                updateListeningNotification("አቤት! ትዕዛዝህን እየጠበቅኩ ነው።")
            } else executeCommand(command)
            return
        }
        if (waitingForCommand && SystemClock.elapsedRealtime() <= armedUntil) executeCommand(heard)
        else {
            waitingForCommand = false
            scheduleListening(450)
        }
    }

    private fun executeCommand(raw: String) {
        val command = cleanTranscript(raw)
        waitingForCommand = false
        when {
            command.contains("stop listening") || command.contains("turn off listening") ||
                command.contains("ማዳመጥ አቁም") || command == "አቁም" ->
                speakAndStop("የድምፅ ማዳመጥን አቁሜያለሁ။")
            command == "back" || command.contains("go back") || command.contains("ተመለስ") ->
                performAccessibilityAction(AccessibilityService.GLOBAL_ACTION_BACK, "ወደ ኋላ ተመልሻለሁ።")
            command == "home" || command.contains("go home") || command.contains("መነሻ") ->
                performAccessibilityAction(AccessibilityService.GLOBAL_ACTION_HOME, "ወደ መነሻ ሄጃለሁ።")
            command.contains("recent apps") || command.contains("recents") || command.contains("የተከፈቱ አፖች") ->
                performAccessibilityAction(AccessibilityService.GLOBAL_ACTION_RECENTS, "የተከፈቱ አፖችን አሳይቻለሁ።")
            command.contains("notifications") || command.contains("notification shade") || command.contains("ማሳወቂያዎች") ->
                performAccessibilityAction(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS, "ማሳወቂያዎችን ከፍቻለሁ።")
            command.contains("quick settings") || command.contains("ፈጣን ቅንብሮች") ->
                performAccessibilityAction(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS, "ፈጣን ቅንብሮችን ከፍቻለሁ።")
            command.contains("screenshot") || command.contains("screen capture") || command.contains("ስክሪንሾት") -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    performAccessibilityAction(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT, "የስክሪን ምስል አንስቻለሁ።")
                } else {
                    speakAndResume("ይህ የAndroid ስሪት Screenshot በዚህ መንገድ አይደግፍም።")
                }
            }
            command.contains("unlock") || command.contains("phone unlocked") ->
                speakAndResume("Pattern Lockን ማለፍ አልችልም። ስልኩን በPatternህ ክፈት።")
            command.contains("lock screen") || command == "lock phone" || command.contains("ስልኩን ቆልፍ") ->
                performLockAction()
            command.contains("flashlight off") || command.contains("flash off") ||
                command.contains("ፍላሽ አጥፋ") || command.contains("ብርሃን አጥፋ") -> setTorch(false)
            command.contains("flashlight on") || command.contains("flash on") ||
                command.contains("ፍላሽ አብራ") || command.contains("ብርሃን አብራ") -> setTorch(true)
            command.contains("flashlight") || command.contains("torch") ||
                command.contains("ፍላሽ") || command.contains("ብርሃን") -> {
                val prefs = getSharedPreferences("ak_ai_voice", MODE_PRIVATE)
                setTorch(!prefs.getBoolean("torch_on", false))
            }
            command.contains("volume up") || command.contains("increase volume") ||
                command.contains("ድምፅ ጨምር") || command.contains("ድምጽ ጨምር") -> adjustVolume(1)
            command.contains("volume down") || command.contains("decrease volume") ||
                command.contains("ድምፅ ቀንስ") || command.contains("ድምጽ ቀንስ") -> adjustVolume(-1)
            command.contains("mute") || command.contains("ድምፅ ዝም") -> {
                val audio = getSystemService(AUDIO_SERVICE) as AudioManager
                audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, 0)
                speakAndResume("ድምፁን ዝም አድርጌያለሁ።")
            }
            command.contains("unmute") || command.contains("ድምፅ አብራ") -> {
                val audio = getSystemService(AUDIO_SERVICE) as AudioManager
                audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, 0)
                speakAndResume("ድምፁን አብርቻለሁ።")
            }
            command.contains("battery") || command.contains("ባትሪ") -> {
                val level = getSystemService(android.os.BatteryManager::class.java)
                    .getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
                speakAndResume("የባትሪ መጠን $level በመቶ ነው።")
            }
            command.contains("time") || command.contains("ስንት ሰዓት") -> {
                val time = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())
                speakAndResume("አሁን ሰዓቱ $time ነው።")
            }
            command.contains("youtube") || command.contains("ዩቲዩብ") || command.contains("ዩቱብ") -> {
                val launch = packageManager.getLaunchIntentForPackage("com.google.android.youtube")
                if (launch == null) speakAndResume("YouTube በስልኩ ላይ አልተገኘም።")
                else postAction("YouTube ክፈት", "በYouTube ለመክፈት ከታች ንካ።", launch, "YouTube ክፈት")
            }
            command.contains("camera") || command.contains("ካሜራ") ->
                postAction("Camera ክፈት", "ካሜራውን ለመክፈት ንካ።", Intent(MediaStore.ACTION_IMAGE_CAPTURE), "Camera ክፈት")
            command.contains("wifi") || command.contains("wi-fi") || command.contains("ዋይፋይ") -> {
                val wifi = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Intent(Settings.Panel.ACTION_WIFI) else Intent(Settings.ACTION_WIFI_SETTINGS)
                postAction("Wi-Fi Settings", "የWi-Fi ቅንብርን ለመክፈት ንካ።", wifi, "Wi-Fi ክፈት")
            }
            command.contains("bluetooth") || command.contains("ብሉቱዝ") ->
                postAction("Bluetooth Settings", "የBluetooth ቅንብርን ለመክፈት ንካ።", Intent(Settings.ACTION_BLUETOOTH_SETTINGS), "Bluetooth ክፈት")
            command.contains("settings") || command.contains("setting") ||
                command.contains("ቅንብር") || command.contains("ሴቲንግ") ->
                postAction("Phone Settings", "የስልክ ቅንብርን ለመክፈት ንካ።", Intent(Settings.ACTION_SETTINGS), "Settings ክፈት")
            command == "lock" || command == "lock phone" || command.contains("ቆልፍ") ->
                performLockAction()
            else -> askGemini(command)
        }
    }

    private fun performAccessibilityAction(action: Int, success: String) {
        if (AkAccessibilityService.perform(action)) speakAndResume(success)
        else speakAndResume("ይህን ለማድረግ AK AI Accessibility ፈቃድን በSettings ውስጥ አንቃ።")
    }

    private fun performLockAction() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            performAccessibilityAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN, "ስልኩን ቆልፌያለሁ።")
        } else {
            speakAndResume("Pattern Lockን በእጅህ አንቃ።")
        }
    }

    private fun setTorch(enabled: Boolean) {
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            speakAndResume("ለፍላሽ መብራት የCamera ፈቃድ ያስፈልጋል። AK AIን ክፈትና ፈቃዱን ስጥ።")
            return
        }
        try {
            val manager = getSystemService(CAMERA_SERVICE) as CameraManager
            val cameraId = manager.cameraIdList.firstOrNull {
                manager.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: error("No flashlight available")
            manager.setTorchMode(cameraId, enabled)
            getSharedPreferences("ak_ai_voice", MODE_PRIVATE).edit().putBoolean("torch_on", enabled).apply()
            speakAndResume(if (enabled) "ፍላሹን አብርቻለሁ።" else "ፍላሹን አጥፍቻለሁ።")
        } catch (error: Exception) {
            speakAndResume("ፍላሹን መቆጣጠር አልተቻለም።")
        }
    }

    private fun adjustVolume(direction: Int) {
        val audio = getSystemService(AUDIO_SERVICE) as AudioManager
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,
            if (direction > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, 0)
        speakAndResume(if (direction > 0) "ድምፅን ጨምሬያለሁ።" else "ድምፅን ቀንሻለሁ።")
    }

    private fun postAction(title: String, message: String, intent: Intent, actionLabel: String) {
        waitingForCommand = false
        val pending = PendingIntent.getActivity(this, ++requestNumber, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) Notification.Builder(this, ACTION_CHANNEL_ID) else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        val notification = builder.setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle(title).setContentText(message).setContentIntent(pending)
            .setAutoCancel(true).addAction(android.R.drawable.ic_menu_view, actionLabel, pending).build()
        getSystemService(NotificationManager::class.java).notify(ACTION_NOTIFICATION_ID, notification)
        speakAndResume("ትዕዛዙን ለማጠናቀቅ በማስታወቂያው ላይ ንካ።")
    }

    private fun readSavedAccessCode(): String? {
        return runCatching {
            val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
            val iv = Base64.decode(prefs.getString("iv", null), Base64.NO_WRAP)
            val encrypted = Base64.decode(prefs.getString("ciphertext", null), Base64.NO_WRAP)
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            val key = store.getKey(KEY_ALIAS, null) as SecretKey
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            String(cipher.doFinal(encrypted), Charsets.UTF_8)
        }.getOrNull()
    }

    private fun askGemini(prompt: String) {
        val accessCode = readSavedAccessCode()
        if (accessCode.isNullOrBlank()) {
            speakAndResume("ይህን ጥያቄ ለመመለስ AK AIን ክፈትና የAI ግንኙነት አድርግ።")
            return
        }
        updateListeningNotification("ጥያቄህን ወደ AK AI እየላክኩ ነው...")
        worker.execute {
            var connection: HttpURLConnection? = null
            try {
                connection = URL(API_URL).openConnection() as HttpURLConnection
                connection.requestMethod = "POST"
                connection.connectTimeout = 12000
                connection.readTimeout = 35000
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.setRequestProperty("x-ak-access-code", accessCode)
                val payload = JSONObject().put("messages",
                    JSONArray().put(JSONObject().put("role", "user").put("text", prompt)))
                connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                val status = connection.responseCode
                val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                val response = runCatching { JSONObject(text) }.getOrElse { JSONObject() }
                if (status !in 200..299) error(response.optString("error", "AI server error ($status)"))
                val answer = response.optString("reply").trim()
                if (answer.isBlank()) error("AK AI ምላሽ አልሰጠም።")
                handler.post { speakAndResume(answer.take(650)) }
            } catch (error: Exception) {
                handler.post { speakAndResume(error.message ?: "AK AI ላይ ግንኙነት አልተሳካም።") }
            } finally {
                connection?.disconnect()
            }
        }
    }

    private fun speakAndResume(message: String) {
        updateListeningNotification("ትዕዛዝ ተፈጽሟል። AK! ብለህ ጥራኝ።")
        speaking = true
        val spoken = if (!amharicTts && message == "አቤት!") "A bet!" else message
        val result = tts?.speak(spoken, TextToSpeech.QUEUE_FLUSH, null,
            "ak-voice-" + SystemClock.elapsedRealtime()) ?: TextToSpeech.ERROR
        if (result == TextToSpeech.ERROR) {
            speaking = false
            scheduleListening(900)
        }
    }

    private fun speakAndStop(message: String) {
        running = false
        destroyRecognizer()
        tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "ak-voice-stop")
        handler.postDelayed({ stopListeningAndSelf() }, 1800)
    }

    private fun stopListeningAndSelf() {
        running = false
        handler.removeCallbacksAndMessages(null)
        destroyRecognizer()
        runCatching { tts?.stop() }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) stopForeground(STOP_FOREGROUND_REMOVE) else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        stopSelf()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        // Keep the foreground listener alive when the app task is swiped away.
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        running = false
        handler.removeCallbacksAndMessages(null)
        destroyRecognizer()
        worker.shutdownNow()
        runCatching { tts?.shutdown() }
        super.onDestroy()
    }
}

class AkAccessibilityService : AccessibilityService() {
    companion object {
        @Volatile private var active: AkAccessibilityService? = null
        fun perform(action: Int): Boolean = active?.let { service ->
            runCatching { service.performGlobalAction(action) }.getOrDefault(false)
        } ?: false
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        active = this
    }

    override fun onAccessibilityEvent(event: android.view.accessibility.AccessibilityEvent?) {
        // This service only exposes explicit Android global actions. It does not read screen text.
    }

    override fun onInterrupt() {}

    override fun onDestroy() {
        if (active === this) active = null
        super.onDestroy()
    }
}
