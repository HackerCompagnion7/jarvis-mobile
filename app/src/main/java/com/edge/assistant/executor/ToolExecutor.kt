package com.edge.assistant.executor

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.util.Log
import android.view.KeyEvent
import org.json.JSONObject

object ToolExecutor {
    private const val TAG = "ToolExecutor"

    data class ExecutionResult(
        val success: Boolean,
        val feedback: String
    )

    /**
     * Executes parsed commands and schemas emitted from Mistral AI.
     */
    fun executeTool(context: Context, toolName: String, argsJsonString: String): ExecutionResult {
        Log.i(TAG, "Entering execution layer. Tool: $toolName, Parameters: $argsJsonString")
        
        return try {
            val json = JSONObject(argsJsonString)
            when (toolName.lowercase()) {
                "open_app" -> {
                    val packageName = json.optString("package_name")
                    openApp(context, packageName)
                }
                "tap_element" -> {
                    val label = json.optString("label")
                    tapElement(label)
                }
                "tap_coordinates" -> {
                    val x = json.optDouble("x", -1.0).toFloat()
                    val y = json.optDouble("y", -1.0).toFloat()
                    tapCoordinates(x, y)
                }
                "write_text" -> {
                    val content = json.optString("text")
                    writeText(content)
                }
                "swipe_scroll" -> {
                    val direction = json.optString("direction", "down")
                    swipeScroll(direction)
                }
                "media_control" -> {
                    val action = json.optString("action")
                    mediaControl(context, action)
                }
                "execute_termux" -> {
                    val command = json.optString("command")
                    executeTermux(context, command)
                }
                "web_search" -> {
                    val query = json.optString("query")
                    webSearch(context, query)
                }
                "take_screenshot" -> {
                    takeScreenshot()
                }
                else -> {
                    ExecutionResult(false, "Herramienta '$toolName' desconocida en el sistema.")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Parsing arguments failed in Executor block.", e)
            ExecutionResult(false, "Fallo al interpretar parámetros: ${e.localizedMessage}")
        }
    }

    private fun openApp(context: Context, packageName: String): ExecutionResult {
        if (packageName.isEmpty()) {
            return ExecutionResult(false, "Falta el nombre de paquete de la aplicación.")
        }
        return try {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName)
            if (launchIntent != null) {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launchIntent)
                ExecutionResult(true, "Abriendo la aplicación $packageName")
            } else {
                ExecutionResult(false, "No se encontró el paquete '$packageName' instalado.")
            }
        } catch (e: Exception) {
            ExecutionResult(false, "Excepción lanzando $packageName: ${e.localizedMessage}")
        }
    }

    private fun tapElement(label: String): ExecutionResult {
        if (label.isEmpty()) return ExecutionResult(false, "No se especificó etiqueta para tocar.")
        val ok = ActionExecutor.clicksNodeLabel(label)
        return if (ok) {
            ExecutionResult(true, "Elemento '$label' presionado correctamente.")
        } else {
            ExecutionResult(false, "No se pudo hacer clic sobre '$label'. Asegúrese de que esté visible.")
        }
    }

    private fun tapCoordinates(x: Float, y: Float): ExecutionResult {
        if (x < 0 || y < 0) return ExecutionResult(false, "Coordenadas X o Y inválidas.")
        val ok = ActionExecutor.tapCoordinates(x, y)
        return if (ok) {
            ExecutionResult(true, "Toque físico en ($x, $y) exitoso.")
        } else {
            ExecutionResult(false, "No se pudo despachar el toque en ($x, $y). ¿Está activo el servicio de accesibilidad?")
        }
    }

    private fun writeText(content: String): ExecutionResult {
        if (content.isEmpty()) return ExecutionResult(false, "Falta texto para escribir.")
        val ok = ActionExecutor.enterText(content)
        return if (ok) {
            ExecutionResult(true, "Escrito: '$content'")
        } else {
            ExecutionResult(false, "Fallo al inyectar texto. ¿Hay un campo de texto con foco visible?")
        }
    }

    private fun swipeScroll(direction: String): ExecutionResult {
        // Standard swipe coordinates based on average device resolutions
        val startX = 500f
        val endX = 500f
        var startY = 1500f
        var endY = 500f // down scroll

        if (direction.lowercase() == "up") {
            startY = 500f
            endY = 1500f
        } else if (direction.lowercase() == "left") {
            // horizontal scroll
            return if (ActionExecutor.swipeCoordinates(800f, 1000f, 200f, 1000f)) {
                ExecutionResult(true, "Desplazamiento horizontal izquierda ejecutado.")
            } else {
                ExecutionResult(false, "Fallo al desplazar horizontalmente.")
            }
        } else if (direction.lowercase() == "right") {
            return if (ActionExecutor.swipeCoordinates(200f, 1000f, 800f, 1000f)) {
                ExecutionResult(true, "Desplazamiento horizontal derecha ejecutado.")
            } else {
                ExecutionResult(false, "Fallo al desplazar horizontalmente.")
            }
        }

        val ok = ActionExecutor.swipeCoordinates(startX, startY, endX, endY)
        return if (ok) {
            ExecutionResult(true, "Desplazado hacia $direction exitosamente.")
        } else {
            ExecutionResult(false, "No se pudo realizar el desplazamiento.")
        }
    }

    private fun mediaControl(context: Context, action: String): ExecutionResult {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return ExecutionResult(false, "Hardware de sonido inaccesible.")

        return try {
            when (action.lowercase()) {
                "play", "pause", "toggle" -> {
                    val event = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
                    audioManager.dispatchMediaKeyEvent(event)
                    ExecutionResult(true, "Multimedia pausado/reproducido.")
                }
                "next" -> {
                    val event = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_NEXT)
                    audioManager.dispatchMediaKeyEvent(event)
                    ExecutionResult(true, "Pista de música adelantada.")
                }
                "previous" -> {
                    val event = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
                    audioManager.dispatchMediaKeyEvent(event)
                    ExecutionResult(true, "Pista de música retrasada.")
                }
                else -> {
                    ExecutionResult(false, "Comando multimedia '$action' desconocido.")
                }
            }
        } catch (e: Exception) {
            ExecutionResult(false, "Fallo multimedia: ${e.localizedMessage}")
        }
    }

    private fun executeTermux(context: Context, command: String): ExecutionResult {
        if (command.isEmpty()) return ExecutionResult(false, "Falta especificar el comando de consola.")
        return try {
            // Emits broadcast targeting Termux:Tasker plugin structures
            val intent = Intent("com.termux.tasker.RUN_COMMAND").apply {
                putExtra("com.termux.tasker.arguments", arrayOf("-c", command))
                putExtra("com.termux.tasker.executable", "/data/data/com.termux/files/usr/bin/bash")
                putExtra("com.termux.tasker.in_background", true)
            }
            context.sendBroadcast(intent)
            ExecutionResult(true, "Comando '$command' enviado a Termux para ejecución.")
        } catch (e: Exception) {
            ExecutionResult(false, "Error broadcast Termux: ${e.localizedMessage}")
        }
    }

    private fun webSearch(context: Context, query: String): ExecutionResult {
        if (query.isEmpty()) return ExecutionResult(false, "Especifique un témino de consulta.")
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=${Uri.encode(query)}")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            ExecutionResult(true, "Buscando '$query' en el navegador web.")
        } catch (e: Exception) {
            ExecutionResult(false, "Fallo al abrir navegador: ${e.localizedMessage}")
        }
    }

    private fun takeScreenshot(): ExecutionResult {
        // Under accessibility context we dispatch GLOBAL_ACTION_TAKE_SCREENSHOT
        val ok = ActionExecutor.performGlobalAction(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT)
        return if (ok) {
            ExecutionResult(true, "Captura de pantalla tomada correctamente.")
        } else {
            // Fallback for pre-API 30 versions manually notification
            ExecutionResult(false, "Fallo al tomar captura. Se necesita Android 11 (API 30+) o superior.")
        }
    }
}
