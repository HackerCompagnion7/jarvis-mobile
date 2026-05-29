package com.edge.assistant.speech

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import com.edge.assistant.coordinator.ServiceCoordinator

object WakeWordEngine {
    private const val TAG = "WakeWordEngine"
    private var wakeWordRecognizer: SpeechRecognizer? = null
    private var isListeningLoop = false
    private lateinit var appContext: Context

    fun start(context: Context) {
        appContext = context.applicationContext
        if (isListeningLoop) return
        isListeningLoop = true

        Log.i(TAG, "Starting wake-word observer. Listening for 'Edge' or 'Hola Edge'...")
        startWakeWordSession()
    }

    private fun startWakeWordSession() {
        if (!isListeningLoop) return

        try {
            if (wakeWordRecognizer == null) {
                wakeWordRecognizer = SpeechRecognizer.createSpeechRecognizer(appContext)
            }

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-ES")
            }

            wakeWordRecognizer?.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}

                override fun onError(error: Int) {
                    // Schedule restart upon session expiration or mute timeouts
                    if (isListeningLoop) {
                        Log.v(TAG, "Wake word cycle reset on error token ($error)")
                        restartSession()
                    }
                }

                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    if (!matches.isNullOrEmpty()) {
                        val text = matches[0].lowercase()
                        Log.d(TAG, "WakeWord analyzer checked phrase: '$text'")
                        
                        if (text.contains("edge") || text.contains("asistente") || text.contains("olla")) {
                            Log.i(TAG, "MATCHED: Wake-word trigger. Launching Speech Session...")
                            // Inform user and kickstart transcription
                            SpeechEngine.speak("¿Diga?")
                            SpeechEngine.startListening(appContext)
                        }
                    }
                    restartSession()
                }

                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            wakeWordRecognizer?.startListening(intent)

        } catch (e: Exception) {
            Log.e(TAG, "Fatal failure starting Speech Recognition loop", e)
            restartSession()
        }
    }

    private fun restartSession() {
        wakeWordRecognizer?.destroy()
        wakeWordRecognizer = null
        // Standard throttle delay of 1.5 seconds to guard looping memory
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            if (isListeningLoop) {
                startWakeWordSession()
            }
        }, 1500)
    }

    fun stop() {
        isListeningLoop = false
        wakeWordRecognizer?.stopListening()
        wakeWordRecognizer?.destroy()
        wakeWordRecognizer = null
        Log.i(TAG, "Wake-word engine successfully terminated.")
    }
}
