package com.edge.assistant.coordinator

import android.content.Context
import android.util.Log
import com.edge.assistant.EdgeApplication
import com.edge.assistant.data.CommandEntry
import com.edge.assistant.executor.ToolExecutor
import com.edge.assistant.network.MistralClient
import com.edge.assistant.speech.SpeechEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

object ServiceCoordinator {
    private const val TAG = "ServiceCoordinator"

    private val scope = CoroutineScope(Dispatchers.Main)
    
    // Listeners for UI notification updates
    interface EventListener {
        fun onStatusUpdate(status: String)
        fun onTranscriptUpdate(text: String)
        fun onHistoryChanged()
    }

    private val listeners = mutableListOf<EventListener>()

    fun registerListener(listener: EventListener) {
        listeners.add(listener)
    }

    fun unregisterListener(listener: EventListener) {
        listeners.remove(listener)
    }

    private fun postStatus(status: String) {
        Log.d(TAG, "Status changed: $status")
        listeners.forEach { it.onStatusUpdate(status) }
    }

    private fun postTranscript(text: String) {
        Log.d(TAG, "Transcript changed: $text")
        listeners.forEach { it.onTranscriptUpdate(text) }
    }

    private fun notifyHistory() {
        listeners.forEach { it.onHistoryChanged() }
    }

    /**
     * Executes a textual or transcribed command through Mistral intelligence or falls back to rules.
     */
    fun processVoiceCommand(context: Context, commandText: String) {
        if (commandText.trim().isEmpty()) return
        
        postTranscript("Comando: \"$commandText\"")
        postStatus("Analizando con Mistral AI...")
        
        scope.launch(Dispatchers.IO) {
            try {
                // Fetch Mistral API Key from private SharedPreferences
                val prefs = context.getSharedPreferences("edge_prefs", Context.MODE_PRIVATE)
                val apiKey = prefs.getString("mistral_key", "") ?: ""
                
                if (apiKey.isEmpty()) {
                    launch(Dispatchers.Main) {
                        postStatus("Error: API Key de Mistral vacía")
                        SpeechEngine.speak("Por favor, configure su llave de Mistral AI en la aplicación.")
                    }
                    saveCommandLog(commandText, "Ninguno", "{}", "No API Key configured", false)
                    return@launch
                }

                // Query the Mistral client (it will return parsed parameters)
                val isSuccess = MistralClient.queryMistralLarge(context, apiKey, commandText) { tool, arguments ->
                    // Callback when a tool action is detected
                    launch(Dispatchers.Main) {
                        postStatus("Construyendo comando: $tool")
                        SpeechEngine.speak("Ejecutando herramienta $tool.")
                    }
                    
                    // Route to ToolExecutor
                    val result = ToolExecutor.executeTool(context, tool, arguments)
                    
                    launch(Dispatchers.Main) {
                        postStatus(if (result.success) "Éxito: $tool" else "Fallo en: $tool")
                        SpeechEngine.speak(result.feedback)
                        postTranscript("Resultado: ${result.feedback}")
                    }
                    
                    saveCommandLog(commandText, tool, arguments, result.feedback, result.success)
                }

                if (!isSuccess) {
                    launch(Dispatchers.Main) {
                        postStatus("Listo")
                        SpeechEngine.speak("No pude identificar las coordenadas de esa acción.")
                    }
                    saveCommandLog(commandText, "Ninguno", "{}", "Command unrecognised in schema", false)
                }

            } catch (e: Exception) {
                Log.e(TAG, "Error executing command pipeline", e)
                launch(Dispatchers.Main) {
                    postStatus("Error de Procesamiento")
                    SpeechEngine.speak("Hubo una interrupción al consultar con el modelo de Mistral.")
                }
                saveCommandLog(commandText, "Error", "{}", e.localizedMessage ?: "Unknown", false)
            }
        }
    }

    private fun saveCommandLog(
        prompt: String,
        tool: String,
        args: String,
        result: String,
        success: Boolean
    ) {
        scope.launch(Dispatchers.IO) {
            try {
                val db = EdgeApplication.database
                val entry = CommandEntry(
                    timestamp = System.currentTimeMillis(),
                    spokenPrompt = prompt,
                    inferredTool = tool,
                    toolArguments = args,
                    executionResult = result,
                    wasSuccessful = success
                )
                db.commandDao().insertCommand(entry)
                launch(Dispatchers.Main) {
                    notifyHistory()
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error logging command in SQLite", e)
            }
        }
    }
}
