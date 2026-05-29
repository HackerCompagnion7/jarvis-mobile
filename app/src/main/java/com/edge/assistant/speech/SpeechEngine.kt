package com.edge.assistant.speech

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.util.Log
import com.edge.assistant.coordinator.ServiceCoordinator
import java.util.Locale

object SpeechEngine {
    private const val TAG = "SpeechEngine"

    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var isListening = false
    private var isTtsReady = false

    fun init(context: Context) {
        // Init SpeechRecognizer safely on Main Thread
        if (SpeechRecognizer.isRecognitionAvailable(context)) {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context)
        } else {
            Log.e(TAG, "Speech Recogniser is missing from this OS configuration.")
        }

        // Init TextToSpeech
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val localeResult = tts?.setLanguage(Locale("es", "ES"))
                if (localeResult == TextToSpeech.LANG_MISSING_DATA || localeResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                    Log.w(TAG, "Spanish language is unavailable for TTS, defaulting to system.")
                    tts?.setLanguage(Locale.getDefault())
                }
                isTtsReady = true
            } else {
                Log.e(TAG, "TTS Initialisation failed.")
            }
        }
    }

    fun speak(text: String) {
        if (isTtsReady && tts != null) {
            Log.d(TAG, "Speaking: $text")
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "EdgeTtsSessionID")
        } else {
            Log.w(TAG, "TTS is unready to process speech strings.")
        }
    }

    fun startListening(context: Context) {
        if (isListening || speechRecognizer == null) return
        isListening = true

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-ES")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        }

        speechRecognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                Log.d(TAG, "Speech listening channels ready.")
            }

            override fun onBeginningOfSpeech() {
                Log.d(TAG, "Beginning of voice activity detected.")
            }

            override fun onRmsChanged(rmsdB: Float) {}

            override fun onBufferReceived(buffer: ByteArray?) {}

            override fun onEndOfSpeech() {
                isListening = false
                Log.d(TAG, "Speech input cycle concluded.")
            }

            override fun onError(error: Int) {
                isListening = false
                val errorMsg = when (error) {
                    SpeechRecognizer.ERROR_AUDIO -> "Audio recording error"
                    SpeechRecognizer.ERROR_CLIENT -> "Client generic malfunction"
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Insufficient permissions"
                    SpeechRecognizer.ERROR_NETWORK -> "Network outage"
                    SpeechRecognizer.ERROR_NO_MATCH -> "No speech match found"
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech service busy"
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Recording silence timeout"
                    else -> "Unknown error"
                }
                Log.e(TAG, "SpeechRecognizer warning: $errorMsg ($error)")
            }

            override fun onResults(results: Bundle?) {
                isListening = false
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                if (!matches.isNullOrEmpty()) {
                    val prompt = matches[0]
                    Log.i(TAG, "Final Speech Result: $prompt")
                    ServiceCoordinator.processVoiceCommand(context, prompt)
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                if (!matches.isNullOrEmpty()) {
                    Log.d(TAG, "Partial Speech: ${matches[0]}")
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        speechRecognizer?.startListening(intent)
    }

    fun stopListening() {
        if (!isListening) return
        isListening = false
        speechRecognizer?.stopListening()
    }

    fun destroy() {
        speechRecognizer?.destroy()
        speechRecognizer = null
        tts?.stop()
        tts?.shutdown()
        tts = null
    }
}
