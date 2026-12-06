package com.akdevelop.akai

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.text.InputType
import android.util.Base64
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import java.util.Locale
import java.util.concurrent.Executors
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class MainActivity : Activity(), TextToSpeech.OnInitListener {
    companion object {
        private const val API_URL = "https://ak-ai-app.vercel.app/api/chat"
        private const val PREFS = "ak_ai_private_settings"
        private const val KEY_ALIAS = "AK_AI_ACCESS_CODE_KEY"
        private const val REQUEST_MIC = 10
        private const val REQUEST_CAMERA = 11
        private const val REQUEST_BG_MIC = 12
        private const val REQUEST_BG_CAMERA = 13
        private const val REQUEST_BG_NOTIFICATIONS = 14
    }

    private val worker = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val history = mutableListOf<Pair<String, String>>()
    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var accessCode: String? = null
    private var torchOn = false
    private var waitingForTorchPermission = false
    private var waitingForSpeechPermission = false
    private var pendingBackgroundStart = false
    private var cameraPermissionAsked = false
    private var notificationPermissionAsked = false
    private var speechLanguage = "am-ET"

    private lateinit var status: TextView
    private lateinit var conversation: TextView
    private lateinit var input: EditText
    private lateinit var sendButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(5, 13, 27)
        window.navigationBarColor = android.graphics.Color.rgb(5, 13, 27)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        tts = TextToSpeech(this, this)
        buildUi()
        accessCode = readSecureCode()
        if (accessCode.isNullOrBlank()) {
            mainHandler.post { showAccessCodeDialog() }
        } else {
            verifySavedCode()
        }
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 18)
            setBackgroundColor(android.graphics.Color.rgb(5, 13, 27))
        }

        val heading = TextView(this).apply {
            text = "AK AI"
            textSize = 30f
            gravity = Gravity.CENTER
            setTextColor(android.graphics.Color.rgb(65, 220, 255))
            setPadding(0, 4, 0, 4)
        }
        val tagline = TextView(this).apply {
            text = "የግል ረዳት • AK DEVELOP"
            textSize = 13f
            gravity = Gravity.CENTER
            setTextColor(android.graphics.Color.LTGRAY)
            setPadding(0, 0, 0, 12)
        }
        status = TextView(this).apply {
            text = "AK AI ዝግጁ ነው። ማይክሮፎንን ወይም የጽሑፍ መልዕክትን ተጠቀም።"
            textSize = 13f
            setTextColor(android.graphics.Color.rgb(65, 220, 255))
            setPadding(8, 8, 8, 12)
        }
        conversation = TextView(this).apply {
            text = "AK AI: ሰላም! አቤት።\n\n"
            textSize = 16f
            setTextColor(android.graphics.Color.WHITE)
            setPadding(14, 14, 14, 14)
            setTextIsSelectable(true)
        }
        val scroll = ScrollView(this).apply {
            isFillViewport = true
            addView(conversation)
        }
        val messageBox = EditText(this).apply {
            hint = "AK AIን ጠይቅ..."
            setHintTextColor(android.graphics.Color.GRAY)
            setTextColor(android.graphics.Color.WHITE)
            textSize = 16f
            maxLines = 4
            setPadding(14, 12, 14, 12)
            setBackgroundColor(android.graphics.Color.rgb(20, 34, 52))
        }
        input = messageBox
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val mic = Button(this).apply {
            text = "🎙 ተናገር"
            setOnClickListener { speechLanguage = "am-ET"; startListening() }
        }
        sendButton = Button(this).apply {
            text = "ላክ"
            setOnClickListener { sendMessage(input.text.toString()) }
        }
        row.addView(mic, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(sendButton, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val tools = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val phone = Button(this).apply {
            text = "የስልክ Settings"
            setOnClickListener {
                runCatching { startActivity(Intent(Settings.ACTION_SETTINGS)) }
                    .onFailure { setStatus("Settings መክፈት አልተቻለም።") }
            }
        }
        val access = Button(this).apply {
            text = "AI ግንኙነት"
            setOnClickListener { showAccessCodeDialog() }
        }
        tools.addView(phone, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        tools.addView(access, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val voiceControls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val backgroundListen = Button(this).apply {
            text = "AK! ዳራ ማዳመጥ ጀምር"
            setOnClickListener { startBackgroundListening() }
        }
        val stopBackground = Button(this).apply {
            text = "ማዳመጥ አቁም"
            setOnClickListener { stopBackgroundListening() }
        }
        voiceControls.addView(backgroundListen, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        voiceControls.addView(stopBackground, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val accessibility = Button(this).apply {
            text = "የስልክ አሰሳ ፈቃድ (Accessibility)"
            setOnClickListener {
                runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                    .onFailure { setStatus("Accessibility Settings መክፈት አልተቻለም።") }
            }
        }

        root.addView(heading)
        root.addView(tagline)
        root.addView(status)
        root.addView(scroll, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        ))
        root.addView(input, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        root.addView(row)
        root.addView(tools)
        root.addView(voiceControls)
        root.addView(accessibility)
        setContentView(root)
    }

    private fun startBackgroundListening() {
        pendingBackgroundStart = true
        continueBackgroundSetup()
    }

    private fun continueBackgroundSetup() {
        if (!pendingBackgroundStart) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_BG_MIC)
            return
        }
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED && !cameraPermissionAsked) {
            cameraPermissionAsked = true
            requestPermissions(arrayOf(Manifest.permission.CAMERA), REQUEST_BG_CAMERA)
            return
        }
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            !notificationPermissionAsked) {
            notificationPermissionAsked = true
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_BG_NOTIFICATIONS)
            return
        }
        pendingBackgroundStart = false
        runCatching {
            val service = Intent(this, AkVoiceService::class.java).setAction(AkVoiceService.ACTION_START)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                startForegroundService(service)
            } else {
                startService(service)
            }
            setStatus("AK! ዳራ ማዳመጥ ጀምሯል። አፑን መዝጋት ትችላለህ።")
        }.onFailure {
            pendingBackgroundStart = false
            setStatus("ዳራ ማዳመጥ መጀመር አልተቻለም። አፑን ክፈትና እንደገና ሞክር።")
        }
    }

    private fun stopBackgroundListening() {
        val stop = Intent(this, AkVoiceService::class.java).setAction(AkVoiceService.ACTION_STOP)
        runCatching { startService(stop) }
        pendingBackgroundStart = false
        setStatus("የዳራ ማዳመጥ እንዲቆም ትዕዛዝ ተልኳል።")
    }

    private fun showAccessCodeDialog() {
        val field = EditText(this).apply {
            hint = "በድር ስሪቱ የምትጠቀምበት የግል ኮድ"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            maxLines = 1
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("AK AI የግል መዳረሻ")
            .setMessage("የAK AI የግል access codeህን አስገባ። የGemini API key አታስገባ።")
            .setView(field)
            .setPositiveButton("አረጋግጥ", null)
            .setNegativeButton("ተወው", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val code = field.text.toString().trim()
                if (code.isEmpty()) {
                    field.error = "ኮዱን አስገባ"
                    return@setOnClickListener
                }
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = false
                setStatus("የAK AI ግንኙነት እየተረጋገጠ ነው...")
                worker.execute {
                    try {
                        apiRequest(JSONObject().put("action", "check"), code)
                        saveSecureCode(code)
                        accessCode = code
                        mainHandler.post {
                            dialog.dismiss()
                            setStatus("AI ተገናኝቷል። ጥያቄህን ላክ።")
                            appendChat("AK AI", "የAI ግንኙነት ተሳክቷል።")
                        }
                    } catch (error: Exception) {
                        mainHandler.post {
                            dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = true
                            setStatus(error.message ?: "ግንኙነት አልተሳካም።")
                        }
                    }
                }
            }
        }
        dialog.show()
    }

    private fun verifySavedCode() {
        val code = accessCode ?: return
        worker.execute {
            try {
                apiRequest(JSONObject().put("action", "check"), code)
                mainHandler.post { setStatus("AI ተገናኝቷል። አቤት!") }
            } catch (error: Exception) {
                clearSecureCode()
                accessCode = null
                mainHandler.post {
                    setStatus("የመዳረሻ ኮድ አልተረጋገጠም። እንደገና አስገባ።")
                    showAccessCodeDialog()
                }
            }
        }
    }

    private fun sendMessage(raw: String) {
        val message = raw.trim()
        if (message.isEmpty()) return
        input.text.clear()

        if (executePhoneCommand(message)) return

        val code = accessCode
        if (code.isNullOrBlank()) {
            appendChat("AK AI", "መጀመሪያ የAI ግንኙነትን አድርግ።")
            showAccessCodeDialog()
            return
        }

        appendChat("አንተ", message)
        history.add("user" to message)
        while (history.size > 8) history.removeAt(0)
        sendButton.isEnabled = false
        setStatus("AK AI እያሰበ ነው...")
        worker.execute {
            try {
                val messages = JSONArray()
                history.forEach { item ->
                    messages.put(JSONObject().put("role", item.first).put("text", item.second))
                }
                val response = apiRequest(JSONObject().put("messages", messages), code)
                val answer = response.optString("reply").trim()
                if (answer.isEmpty()) error("AK AI ባዶ መልስ መልሷል።")
                history.add("assistant" to answer)
                while (history.size > 8) history.removeAt(0)
                mainHandler.post {
                    appendChat("AK AI", answer)
                    setStatus("AK AI ዝግጁ ነው።")
                    speak(answer.take(350))
                    sendButton.isEnabled = true
                }
            } catch (error: Exception) {
                mainHandler.post {
                    appendChat("AK AI", error.message ?: "ስህተት ተፈጥሯል።")
                    setStatus("ግንኙነት አልተሳካም።")
                    sendButton.isEnabled = true
                    if (error.message?.contains("UNAUTHORIZED", true) == true) {
                        clearSecureCode()
                        accessCode = null
                        showAccessCodeDialog()
                    }
                }
            }
        }
    }

    private fun apiRequest(body: JSONObject, code: String): JSONObject {
        val connection = (URL(API_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000
            readTimeout = 35000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("x-ak-access-code", code)
        }
        try {
            connection.outputStream.use { output ->
                output.write(body.toString().toByteArray(Charsets.UTF_8))
            }
            val statusCode = connection.responseCode
            val stream = if (statusCode in 200..299) connection.inputStream else connection.errorStream
            val responseText = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val json = runCatching { JSONObject(responseText) }.getOrElse { JSONObject() }
            if (statusCode !in 200..299) {
                val codeName = json.optString("code")
                val detail = json.optString("error", "Server error ($statusCode)")
                throw IllegalStateException(if (codeName.isBlank()) detail else "$codeName: $detail")
            }
            return json
        } finally {
            connection.disconnect()
        }
    }

    private fun executePhoneCommand(raw: String): Boolean {
        val command = raw.lowercase(Locale.ROOT)
        when {
            command.contains("youtube") || command.contains("ዩቲዩብ") || command.contains("ዩቱብ") -> {
                val launch = packageManager.getLaunchIntentForPackage("com.google.android.youtube")
                if (launch == null) say("YouTube በስልክህ ላይ አልተገኘም።")
                else runCatching { startActivity(launch); say("YouTube እከፍታለሁ።") }
                    .onFailure { say("YouTube መክፈት አልተቻለም።") }
            }
            command.contains("camera") || command.contains("ካሜራ") -> {
                runCatching {
                    startActivity(Intent(MediaStore.ACTION_IMAGE_CAPTURE))
                    say("ካሜራውን እከፍታለሁ።")
                }.onFailure { say("ካሜራ መክፈት አልተቻለም።") }
            }
            command.contains("flashlight") || command.contains("torch") ||
                command.contains("ፍላሽ") || command.contains("ብርሃን") -> toggleTorch()
            command.contains("volume up") || command.contains("ድምፅ ጨምር") ||
                command.contains("ድምጽ ጨምር") -> changeVolume(1)
            command.contains("volume down") || command.contains("ድምፅ ቀንስ") ||
                command.contains("ድምጽ ቀንስ") -> changeVolume(-1)
            command.contains("wifi") || command.contains("wi-fi") || command.contains("ዋይፋይ") -> {
                openSettingsPanel(Settings.Panel.ACTION_WIFI, "Wi-Fi")
            }
            command.contains("bluetooth") || command.contains("ብሉቱዝ") -> {
                runCatching {
                    startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                    say("የBluetooth ቅንብርን እከፍታለሁ።")
                }.onFailure { say("Bluetooth Settings መክፈት አልተቻለም።") }
            }
            command.contains("settings") || command.contains("ሴቲንግ") ||
                command.contains("ቅንብር") -> {
                runCatching {
                    startActivity(Intent(Settings.ACTION_SETTINGS))
                    say("የስልክ ቅንብርን እከፍታለሁ።")
                }.onFailure { say("Settings መክፈት አልተቻለም።") }
            }
            command.contains("lock") || command.contains("ቆልፍ") -> {
                say("Pattern Lock እንደተቀመጠ ይቆያል። ስልኩን በእጅህ ቆልፍ።")
            }
            else -> return false
        }
        return true
    }

    private fun openSettingsPanel(action: String, label: String) {
        runCatching {
            startActivity(Intent(action))
            say("$label ቅንብርን እከፍታለሁ።")
        }.onFailure {
            runCatching { startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) }
                .onSuccess { say("$label Settings እከፍታለሁ።") }
                .onFailure { say("$label Settings መክፈት አልተቻለም።") }
        }
    }

    private fun changeVolume(direction: Int) {
        runCatching {
            val audio = getSystemService(AUDIO_SERVICE) as AudioManager
            val current = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
            val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            audio.setStreamVolume(
                AudioManager.STREAM_MUSIC,
                (current + direction).coerceIn(0, max),
                0
            )
            say(if (direction > 0) "ድምፅን ጨምሬያለሁ።" else "ድምፅን ቀንሻለሁ።")
        }.onFailure { say("የድምፅ መቆጣጠሪያው አልተሳካም።") }
    }

    private fun toggleTorch() {
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            waitingForTorchPermission = true
            requestPermissions(arrayOf(Manifest.permission.CAMERA), REQUEST_CAMERA)
            return
        }
        runCatching {
            val manager = getSystemService(CAMERA_SERVICE) as CameraManager
            val id = manager.cameraIdList.firstOrNull {
                manager.getCameraCharacteristics(it)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: error("Flash hardware unavailable")
            torchOn = !torchOn
            manager.setTorchMode(id, torchOn)
            say(if (torchOn) "ፍላሹን አብርቻለሁ።" else "ፍላሹን አጥፍቻለሁ።")
        }.onFailure { say("ፍላሹን መቆጣጠር አልተቻለም።") }
    }

    private fun startListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            setStatus("የድምፅ መቀበያ አገልግሎት አልተገኘም። Google app / Speech Servicesን አዘምንና እንደገና ሞክር።")
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            waitingForSpeechPermission = true
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_MIC)
            return
        }

        // The foreground listener and the in-app button must not compete for the microphone.
        runCatching { stopService(Intent(this, AkVoiceService::class.java)) }
        destroyRecognizer()

        try {
            val speech = SpeechRecognizer.createSpeechRecognizer(this)
            recognizer = speech
            speech.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    setStatus(if (speechLanguage == "am-ET") "እየሰማሁ ነው... በአማርኛ ተናገር።" else "እየሰማሁ ነው... Speak clearly in English.")
                }
                override fun onBeginningOfSpeech() {
                    setStatus("ድምፅህን እየሰማሁ ነው...")
                }
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {
                    setStatus("የተናገርከውን እየተረጎምኩ ነው...")
                }
                override fun onError(error: Int) {
                    destroyRecognizer()
                    if ((error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                         error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE) &&
                        speechLanguage != "en-US") {
                        speechLanguage = "en-US"
                        setStatus("የአማርኛ ድምፅ መለየት በስልኩ ላይ አልተገኘም። English እየሞከርኩ ነው...")
                        mainHandler.postDelayed({ startListening() }, 700)
                        return
                    }
                    val message = when (error) {
                        SpeechRecognizer.ERROR_AUDIO ->
                            "የማይክሮፎን ድምፅ ማንበብ አልተቻለም። ማይክሮፎኑን እና የስልኩን ድምፅ ቅንብር ፈትሽ።"
                        SpeechRecognizer.ERROR_CLIENT ->
                            "የድምፅ አገልግሎቱ ተቋርጧል። አፑን እንደገና ክፈትና ሞክር።"
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                            "የማይክሮፎን ፈቃድ የለውም። Settings > Apps > AK AI > Permissions > Microphone ውስጥ Allow አድርግ።"
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                            "የድምፅ መለየት ኔትወርክ ችግር አለበት። Internetን ፈትሽና እንደገና ሞክር።"
                        SpeechRecognizer.ERROR_NO_MATCH ->
                            "ድምፅህን ተቀብዬ መለየት አልቻልኩም። በቀስታና በግልጽ እንደገና ተናገር።"
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
                            "የድምፅ አገልግሎቱ በሌላ ማዳመጥ ተይዟል። ሌላ የድምፅ አፕ ዝጋና እንደገና ሞክር።"
                        SpeechRecognizer.ERROR_SERVER ->
                            "የድምፅ አገልግሎቱ ሰርቨር ስህተት አጋጥሞታል። ትንሽ ቆይተህ ሞክር።"
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                            "ምንም ድምፅ አልተሰማም። ማይክሮፎኑ አጠገብ ተናገርና ሞክር።"
                        else -> "የድምፅ መለየት ስህተት ተፈጥሯል (code $error)። እንደገና ሞክር።"
                    }
                    setStatus(message)
                }
                override fun onResults(results: Bundle?) {
                    val words = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull().orEmpty()
                    destroyRecognizer()
                    if (words.isNotBlank()) {
                        setStatus("የተሰማው: $words")
                        sendMessage(words)
                    } else {
                        setStatus("ምንም ንግግር አልተለየም። እንደገና ሞክር።")
                    }
                }
                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull().orEmpty()
                    if (partial.isNotBlank()) setStatus("እየሰማሁ: $partial")
                }
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            val request = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, speechLanguage)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, speechLanguage)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, packageName)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, false)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 700L)
            }
            setStatus(if (speechLanguage == "am-ET") "ማይክሮፎኑን እያዘጋጀሁ ነው..." else "English voice recognition is starting...")
            speech.startListening(request)
        } catch (error: Exception) {
            destroyRecognizer()
            setStatus("ማይክሮፎኑን ማስነሳት አልተቻለም: ${error.message ?: "Unknown error"}")
        }
    }

    private fun destroyRecognizer() {
        runCatching { recognizer?.cancel() }
        runCatching { recognizer?.destroy() }
        recognizer = null
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        val granted = grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED
        when (requestCode) {
            REQUEST_BG_MIC -> {
                if (granted) continueBackgroundSetup() else {
                    pendingBackgroundStart = false
                    setStatus("ዳራ ማዳመጥ ለመጀመር የማይክሮፎን ፈቃድ ያስፈልጋል።")
                }
            }
            REQUEST_BG_CAMERA, REQUEST_BG_NOTIFICATIONS -> continueBackgroundSetup()
            REQUEST_MIC -> {
                if (granted && waitingForSpeechPermission) {
                    waitingForSpeechPermission = false
                    startListening()
                } else if (!granted) {
                    say("የማይክሮፎን ፈቃድ ያስፈልጋል።")
                }
            }
            REQUEST_CAMERA -> {
                if (granted && waitingForTorchPermission) {
                    waitingForTorchPermission = false
                    toggleTorch()
                } else if (!granted) {
                    say("ለፍላሽ መብራት የCamera ፈቃድ ያስፈልጋል።")
                }
            }
        }
    }

    private fun appendChat(speaker: String, message: String) {
        conversation.append("$speaker:\n$message\n\n")
    }

    private fun setStatus(message: String) {
        status.text = message
    }

    private fun say(message: String) {
        setStatus(message)
        appendChat("AK AI", message)
        speak(message)
    }

    private fun speak(message: String) {
        tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "ak-ai-response")
    }

    override fun onInit(result: Int) {
        if (result == TextToSpeech.SUCCESS) {
            val amharic = Locale("am", "ET")
            val available = tts?.isLanguageAvailable(amharic) ?: TextToSpeech.LANG_NOT_SUPPORTED
            tts?.language = if (available >= TextToSpeech.LANG_AVAILABLE) amharic else Locale.US
        }
    }

    private fun readSecureCode(): String? {
        return runCatching {
            val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
            val iv = Base64.decode(prefs.getString("iv", null), Base64.NO_WRAP)
            val encrypted = Base64.decode(prefs.getString("ciphertext", null), Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, loadOrCreateKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(encrypted), Charsets.UTF_8)
        }.getOrNull()
    }

    private fun saveSecureCode(value: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, loadOrCreateKey())
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
            .putString("iv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .putString("ciphertext", Base64.encodeToString(encrypted, Base64.NO_WRAP))
            .apply()
    }

    private fun clearSecureCode() {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit().clear().apply()
    }

    private fun loadOrCreateKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = store.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    override fun onDestroy() {
        recognizer?.destroy()
        tts?.shutdown()
        worker.shutdownNow()
        super.onDestroy()
    }
}
