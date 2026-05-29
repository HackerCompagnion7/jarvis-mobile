package com.edge.assistant.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.util.Log
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import com.edge.assistant.R
import com.edge.assistant.coordinator.ServiceCoordinator
import com.edge.assistant.speech.SpeechEngine
import kotlin.math.abs

class OverlayManager(private val context: Context) : ServiceCoordinator.EventListener {
    private const val TAG = "OverlayManager"

    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val layoutInflater = LayoutInflater.from(context)

    // UI View structures
    private var bubbleView: View? = null
    private var panelView: View? = null

    // Window configurations
    private lateinit var bubbleParams: WindowManager.LayoutParams
    private lateinit var panelParams: WindowManager.LayoutParams

    private var isPanelOpen = false

    init {
        ServiceCoordinator.registerListener(this)
        setupParams()
    }

    private fun setupParams() {
        val layoutType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        // Configuration for floating idle bubble
        bubbleParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 100
            y = 500
        }

        // Configuration for interactive console drawer (focusable when opened)
        panelParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutType,
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }
    }

    /**
     * Spawns floating idle orb bubble on top of screen content
     */
    @SuppressLint("ClickableViewAccessibility")
    fun showBubble() {
        if (bubbleView != null) return

        try {
            bubbleView = layoutInflater.inflate(R.layout.overlay_bubble, null)
            
            // Handle tactile dragging mechanics
            var initialX = 0
            var initialY = 0
            var initialTouchX = 0f
            var initialTouchY = 0f
            var lastTouchTime = 0L

            bubbleView?.setOnTouchListener { _, event ->
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        initialX = bubbleParams.x
                        initialY = bubbleParams.y
                        initialTouchX = event.rawX
                        initialTouchY = event.rawY
                        lastTouchTime = System.currentTimeMillis()
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        bubbleParams.x = initialX + (event.rawX - initialTouchX).toInt()
                        bubbleParams.y = initialY + (event.rawY - initialTouchY).toInt()
                        windowManager.updateViewLayout(bubbleView, bubbleParams)
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        val duration = System.currentTimeMillis() - lastTouchTime
                        val distanceX = abs(event.rawX - initialTouchX)
                        val distanceY = abs(event.rawY - initialTouchY)

                        // Threshold to distinguish dragging vs quick click tap
                        if (duration < 250 && distanceX < 15 && distanceY < 15) {
                            Log.d(TAG, "Quick tap detected. Toggling terminal drawer...")
                            togglePanel()
                        }
                        true
                    }
                    else -> false
                }
            }

            windowManager.addView(bubbleView, bubbleParams)
            Log.i(TAG, "Floating air-bubble overlays bound successfully.")
        } catch (e: Exception) {
            Log.e(TAG, "WindowManager.addView failed for bubble overlay", e)
        }
    }

    private fun togglePanel() {
        if (isPanelOpen) {
            closePanel()
        } else {
            openPanel()
        }
    }

    private fun openPanel() {
        if (panelView != null) return
        try {
            panelView = layoutInflater.inflate(R.layout.overlay_panel, null)

            // Setup buttons and bindings
            val btnClose = panelView?.findViewById<ImageView>(R.id.btn_close_panel)
            val btnMic = panelView?.findViewById<Button>(R.id.btn_mic_toggle)
            val btnSend = panelView?.findViewById<ImageButton>(R.id.btn_send_manual)
            val inputField = panelView?.findViewById<EditText>(R.id.input_manual_command)

            btnClose?.setOnClickListener {
                closePanel()
            }

            btnMic?.setOnClickListener {
                SpeechEngine.speak("Escuchando órdenes...")
                SpeechEngine.startListening(context)
            }

            btnSend?.setOnClickListener {
                val query = inputField?.text?.toString() ?: ""
                if (query.trim().isNotEmpty()) {
                    inputField?.text?.clear()
                    ServiceCoordinator.processVoiceCommand(context, query)
                }
            }

            windowManager.addView(panelView, panelParams)
            isPanelOpen = true
            
            // Transition bubble to dim-mode
            bubbleView?.alpha = 0.4f
        } catch (e: Exception) {
            Log.e(TAG, "WindowManager.addView failed for panel overlay", e)
        }
    }

    fun closePanel() {
        if (panelView == null) return
        try {
            windowManager.removeView(panelView)
            panelView = null
            isPanelOpen = false
            
            // Restore bubble opacity
            bubbleView?.alpha = 1.0f
        } catch (e: Exception) {
            Log.e(TAG, "Failed window detach for overlay panels", e)
        }
    }

    fun removeAll() {
        closePanel()
        if (bubbleView != null) {
            try {
                windowManager.removeView(bubbleView)
                bubbleView = null
            } catch (e: Exception) {
                Log.e(TAG, "Failed to remove float bubble", e)
            }
        }
        ServiceCoordinator.unregisterListener(this)
    }

    // Coordinated state change updaters
    override fun onStatusUpdate(status: String) {
        panelView?.let { panel ->
            val txtStatus = panel.findViewById<TextView>(R.id.panel_status)
            txtStatus?.post {
                txtStatus.text = status
            }
        }
    }

    override fun onTranscriptUpdate(text: String) {
        panelView?.let { panel ->
            val txtTranscript = panel.findViewById<TextView>(R.id.txt_transcription)
            txtTranscript?.post {
                txtTranscript.text = text
            }
        }
    }

    override fun onHistoryChanged() {
        // Handled directly inside MainActivity database observer logs
    }
}
