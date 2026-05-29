package com.edge.assistant.network

import android.content.Context
import android.util.Log
import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Call
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.Header
import retrofit2.http.POST
import java.util.concurrent.TimeUnit

// Model structures representing Mistral Chat Completions Payload
data class ChatRequest(
    val model: String = "mistral-large-latest",
    val messages: List<Message>,
    val tools: List<ToolDefinition>? = null,
    @SerializedName("tool_choice") val toolChoice: String? = null
)

data class Message(
    val role: String,
    val content: String
)

data class ToolDefinition(
    val type: String = "function",
    val function: FunctionDetail
)

data class FunctionDetail(
    val name: String,
    val description: String,
    val parameters: ParametersSchema
)

data class ParametersSchema(
    val type: String = "object",
    val properties: Map<String, PropertyDetail>,
    val required: List<String>
)

data class PropertyDetail(
    val type: String,
    val description: String,
    val enum: List<String>? = null
)

data class ChatResponse(
    val choices: List<Choice>?
)

data class Choice(
    val message: ResponseMessage?
)

data class ResponseMessage(
    val role: String,
    val content: String?,
    @SerializedName("tool_calls") val toolCalls: List<ToolCall>?
)

data class ToolCall(
    val id: String,
    val type: String,
    val function: FunctionCallDetail
)

data class FunctionCallDetail(
    val name: String,
    val arguments: String
)

interface MistralService {
    @POST("v1/chat/completions")
    fun getChatCompletion(
        @Header("Authorization") authHeader: String,
        @Body request: ChatRequest
    ): Call<ChatResponse>
}

object MistralClient {
    private const val TAG = "MistralClient"
    private const val BASE_URL = "https://api.mistral.ai/"

    private var retrofitService: MistralService? = null

    private fun getService(): MistralService {
        return retrofitService ?: synchronized(this) {
            val logging = HttpLoggingInterceptor().apply {
                level = HttpLoggingInterceptor.Level.BODY
            }
            val okHttpClient = OkHttpClient.Builder()
                .addInterceptor(logging)
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .build()

            val retrofit = Retrofit.Builder()
                .baseUrl(BASE_URL)
                .client(okHttpClient)
                .addConverterFactory(GsonConverterFactory.create())
                .build()

            val service = retrofit.create(MistralService::class.java)
            retrofitService = service
            service
        }
    }

    /**
     * Executes synchronous call to Mistral AI endpoint with proper tools payload.
     * Returns true if execution flows properly, invoking callback on match.
     */
    fun queryMistralLarge(
        context: Context,
        apiKey: String,
        userPrompt: String,
        onToolExecuted: (tool: String, args: String) -> Unit
    ): Boolean {
        try {
            val service = getService()
            val authHeader = "Bearer $apiKey"

            // Define tools schema for Mistral Large models
            val tools = listSupportedTools()
            
            val request = ChatRequest(
                messages = listOf(
                    Message(role = "system", content = "Eres Edge Assistant, un copiloto de automatización nativo de Android. El usuario te dará comandos de voz naturales. Elige la mejor herramienta para completarlos. Si no es un comando de automatización directo, responde amablemente indicándolo."),
                    Message(role = "user", content = userPrompt)
                ),
                tools = tools
            )

            val call = service.getChatCompletion(authHeader, request)
            val response = call.execute()

            if (response.isSuccessful) {
                val body = response.body()
                val choice = body?.choices?.firstOrNull()
                val msg = choice?.message

                if (msg?.toolCalls != null && msg.toolCalls.isNotEmpty()) {
                    for (toolCall in msg.toolCalls) {
                        val name = toolCall.function.name
                        val args = toolCall.function.arguments
                        Log.i(TAG, "Mistral selected tool: $name with parameters: $args")
                        onToolExecuted(name, args)
                    }
                    return true
                } else if (msg?.content != null) {
                    Log.i(TAG, "Mistral raw response: ${msg.content}")
                    // No tool called but raw response returned
                    return false
                }
            } else {
                Log.e(TAG, "Mistral server returned error code: ${response.code()} / ${response.errorBody()?.string()}")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Retrofit client failed network handshake", e)
        }
        return false
    }

    private fun listSupportedTools(): List<ToolDefinition> {
        return listOf(
            ToolDefinition(
                function = FunctionDetail(
                    name = "open_app",
                    description = "Abre una aplicación de Android mediante su ID de paquete.",
                    parameters = ParametersSchema(
                        properties = mapOf(
                            "package_name" to PropertyDetail("string", "El package name de Android (ej: 'com.google.android.youtube', 'com.android.chrome')")
                        ),
                        required = listOf("package_name")
                    )
                )
            ),
            ToolDefinition(
                function = FunctionDetail(
                    name = "tap_element",
                    description = "Hace clic en un botón, enlace o campo de texto visible buscando su etiqueta.",
                    parameters = ParametersSchema(
                        properties = mapOf(
                            "label" to PropertyDetail("string", "Texto o identificador del botón en pantalla (ej: 'Buscar', 'Enviar', 'Siguiente')")
                        ),
                        required = listOf("label")
                    )
                )
            ),
            ToolDefinition(
                function = FunctionDetail(
                    name = "tap_coordinates",
                    description = "Presiona exactamente en unas coordenadas de pixeles físicos (X, Y).",
                    parameters = ParametersSchema(
                        properties = mapOf(
                            "x" to PropertyDetail("number", "Coordenada horizontal X en pixeles"),
                            "y" to PropertyDetail("number", "Coordenada vertical Y en pixeles")
                        ),
                        required = listOf("x", "y")
                    )
                )
            ),
            ToolDefinition(
                function = FunctionDetail(
                    name = "write_text",
                    description = "Sustituye e inyecta texto dentro de un campo de texto activo con foco actual.",
                    parameters = ParametersSchema(
                        properties = mapOf(
                            "text" to PropertyDetail("string", "El contenido exacto de texto que se desea escribir.")
                        ),
                        required = listOf("text")
                    )
                )
            ),
            ToolDefinition(
                function = FunctionDetail(
                    name = "swipe_scroll",
                    description = "Realiza un deslizamiento/gesto en la pantalla (scroll).",
                    parameters = ParametersSchema(
                        properties = mapOf(
                            "direction" to PropertyDetail("string", "Dirección del deslizamiento.", enum = listOf("up", "down", "left", "right"))
                        ),
                        required = listOf("direction")
                    )
                )
            ),
            ToolDefinition(
                function = FunctionDetail(
                    name = "execute_termux",
                    description = "Envía una orden directa de comandos bash shell para ejecutar de fondo en Termux.",
                    parameters = ParametersSchema(
                        properties = mapOf(
                            "command" to PropertyDetail("string", "El script/comando bash (ej: 'neofetch', 'apt upgrade -y')")
                        ),
                        required = listOf("command")
                    )
                )
            ),
            ToolDefinition(
                function = FunctionDetail(
                    name = "web_search",
                    description = "Busca información realizando una búsqueda en Google en el navegador.",
                    parameters = ParametersSchema(
                        properties = mapOf(
                            "query" to PropertyDetail("string", "Texto o frase a buscar en Google")
                        ),
                        required = listOf("query")
                    )
                )
            ),
            ToolDefinition(
                function = FunctionDetail(
                    name = "take_screenshot",
                    description = "Toma una captura de pantalla completa del teléfono en tiempo real.",
                    parameters = ParametersSchema(
                        properties = mapOf(),
                        required = listOf()
                    )
                )
            )
        )
    }
}
