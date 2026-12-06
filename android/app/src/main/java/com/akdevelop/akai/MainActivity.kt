package com.akdevelop.akai

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale

class MainActivity : Activity(), TextToSpeech.OnInitListener {
    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private lateinit var status: TextView
    private lateinit var transcript: TextView
    private var torchOn = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(5, 13, 27)
        window.navigationBarColor = android.graphics.Color.rgb(5, 13, 27)
        tts = TextToSpeech(this, this)
        buildUi()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(28, 36, 28, 36)
            setBackgroundColor(android.graphics.Color.rgb(5, 13, 27))
        }
        val title = TextView(this).apply {
            text = "AK AI"
            textSize = 34f
            setTextColor(android.graphics.Color.rgb(65, 220, 255))
            gravity = Gravity.CENTER
        }
        status = TextView(this).apply {
            text = "Private Android assistant • Pattern lock stays enabled"
            textSize = 14f
            setTextColor(android.graphics.Color.LTGRAY)
            gravity = Gravity.CENTER
            setPadding(0, 18, 0, 20)
        }
        transcript = TextView(this).apply {
            text = "Tap the microphone and speak a command."
            textSize = 18f
            setTextColor(android.graphics.Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(8, 24, 8, 24)
        }
        val mic = Button(this).apply {
            text = "Speak to AK"
            setOnClickListener { startListening() }
        }
        val settings = Button(this).apply {
            text = "Phone settings"
            setOnClickListener { startActivity(Intent(Settings.ACTION_SETTINGS)) }
        }
        root.addView(title); root.addView(status); root.addView(transcript); root.addView(mic); root.addView(settings)
        setContentView(root)
    }

    private fun startListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { say("Speech recognition is unavailable."); return }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 10); return
        }
        recognizer?.destroy()
        recognizer = SpeechRecognizer.createSpeechRecognizer(this).also { sr ->
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) { status.text = "Listening…" }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() { status.text = "Processing…" }
                override fun onError(error: Int) { status.text = "Couldn't hear that. Tap to retry." }
                override fun onResults(results: Bundle?) {
                    val words = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                    transcript.text = words
                    handleCommand(words.lowercase(Locale.ROOT))
                }
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "am-ET")
            }
            sr.startListening(intent)
        }
    }

    private fun handleCommand(command: String) {
        when {
            command.contains("youtube") -> launchPackage("com.google.android.youtube", "YouTube")
            command.contains("camera") || command.contains("ካሜራ") ->
                runCatching { startActivity(Intent("android.media.action.IMAGE_CAPTURE")); say("Opening camera.") }
                    .onFailure { say("I couldn't open the camera.") }
            command.contains("flashlight") || command.contains("ፍላሽ") -> toggleTorch()
            command.contains("volume up") || command.contains("ድምፅ ጨምር") -> changeVolume(1)
            command.contains("volume down") || command.contains("ድምፅ ቀንስ") -> changeVolume(-1)
            command.contains("wifi") || command.contains("ዋይፋይ") -> openPanel(Settings.Panel.ACTION_WIFI)
            command.contains("bluetooth") || command.contains("ብሉቱዝ") -> openPanel(Settings.Panel.ACTION_BLUETOOTH)
            command.contains("settings") || command.contains("ሴቲንግ") ->
                runCatching { startActivity(Intent(Settings.ACTION_SETTINGS)); say("Opening settings.") }
                    .onFailure { say("I couldn't open settings.") }
            command.contains("lock") || command.contains("ቆልፍ") ->
                say("Pattern lock remains enabled. Please lock the phone manually.")
            else -> say("I heard you. This command is not supported yet.")
        }
    }

    private fun launchPackage(packageName: String, label: String) {
        val launch = packageManager.getLaunchIntentForPackage(packageName)
        if (launch == null) say("$label is not installed.")
        else runCatching { startActivity(launch); say("Opening $label.") }.onFailure { say("Couldn't open $label.") }
    }

    private fun openPanel(action: String) {
        runCatching { startActivity(Intent(action)); say("Opening controls.") }
            .onFailure { say("This control panel is unavailable. Open Settings manually.") }
    }

    private fun changeVolume(direction: Int) {
        val audio = getSystemService(AUDIO_SERVICE) as AudioManager
        val current = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, (current + direction).coerceIn(0, max), 0)
        say(if (direction > 0) "Volume increased." else "Volume decreased.")
    }

    private fun toggleTorch() {
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.CAMERA), 11); return
        }
        runCatching {
            val manager = getSystemService(CAMERA_SERVICE) as CameraManager
            val id = manager.cameraIdList.firstOrNull {
                manager.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: error("No flash")
            torchOn = !torchOn
            manager.setTorchMode(id, torchOn)
            say(if (torchOn) "Flashlight on." else "Flashlight off.")
        }.onFailure { say("I couldn't control the flashlight.") }
    }

    private fun say(message: String) {
        status.text = message
        tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "ak-response")
    }

    override fun onInit(result: Int) {
        if (result == TextToSpeech.SUCCESS) {
            val am = Locale("am", "ET")
            tts?.language = if ((tts?.isLanguageAvailable(am) ?: -2) >= TextToSpeech.LANG_AVAILABLE) am else Locale.US
        }
    }

    override fun onDestroy() {
        recognizer?.destroy(); tts?.shutdown(); super.onDestroy()
    }
}
