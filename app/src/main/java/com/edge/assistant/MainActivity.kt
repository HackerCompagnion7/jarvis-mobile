package com.edge.assistant

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.TextUtils
import android.util.Log
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.edge.assistant.coordinator.ServiceCoordinator
import com.edge.assistant.data.AppDatabase
import com.edge.assistant.service.EdgeAccessibilityService
import com.edge.assistant.service.EdgeService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : AppCompatActivity(), ServiceCoordinator.EventListener {

    private lateinit var txtServiceStatus: TextView
    private lateinit var txtPermOverlayStatus: TextView
    private lateinit var txtPermAccessibilityStatus: TextView
    private lateinit var txtPermMicStatus: TextView
    private lateinit var txtHistoryConsole: TextView
    private lateinit var inputApiKey: EditText

    private lateinit var btnToggleService: Button
    private lateinit var btnTestOverlay: Button
    private lateinit var btnGrantOverlay: Button
    private lateinit var btnGrantAccessibility: Button
    private lateinit var btnGrantMic: Button
    private lateinit var btnSaveConfig: Button
    private lateinit var btnClearHistory: TextView

    private val micRequestCode = 101

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // Bind layout views
        txtServiceStatus = findViewById(R.id.txt_service_status)
        txtPermOverlayStatus = findViewById(R.id.txt_perm_overlay_status)
        txtPermAccessibilityStatus = findViewById(R.id.txt_perm_accessibility_status)
        txtPermMicStatus = findViewById(R.id.txt_perm_mic_status)
        txtHistoryConsole = findViewById(R.id.txt_history_console)
        inputApiKey = findViewById(R.id.input_api_key)

        btnToggleService = findViewById(R.id.btn_toggle_service)
        btnTestOverlay = findViewById(R.id.btn_test_overlay)
        btnGrantOverlay = findViewById(R.id.btn_grant_overlay)
        btnGrantAccessibility = findViewById(R.id.btn_grant_accessibility)
        btnGrantMic = findViewById(R.id.btn_grant_mic)
        btnSaveConfig = findViewById(R.id.btn_save_config)
        btnClearHistory = findViewById(R.id.btn_clear_history)

        // Register coordinator hooks
        ServiceCoordinator.registerListener(this)

        // Load cached credentials
        loadCachedApiKey()

        // Sync visual permissions states
        refreshPermissionStates()

        // Bind interactive event handlers
        setupActionListeners()

        // Load SQL command log history
        reloadHistoryConsole()
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionStates()
    }

    override fun onDestroy() {
        ServiceCoordinator.unregisterListener(this)
        super.onDestroy()
    }

    private fun setupActionListeners() {
        btnSaveConfig.setOnClickListener {
            val key = inputApiKey.text.toString().trim()
            val prefs = getSharedPreferences("edge_prefs", Context.MODE_PRIVATE)
            prefs.edit().putString("mistral_key", key).apply()
            Toast.makeText(this, "API Key guardada con éxito.", Toast.LENGTH_SHORT).show()
        }

        btnGrantOverlay.setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val intent = Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
                startActivity(intent)
            } else {
                Toast.makeText(this, "Permiso overlay automático para API inferior.", Toast.LENGTH_LONG).show()
            }
        }

        btnGrantAccessibility.setOnClickListener {
            val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
            startActivity(intent)
        }

        btnGrantMic.setOnClickListener {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.RECORD_AUDIO),
                micRequestCode
            )
        }

        btnToggleService.setOnClickListener {
            toggleBackgroundService()
        }

        btnTestOverlay.setOnClickListener {
            val isRunning = isServiceRunning(EdgeService::class.java)
            if (isRunning) {
                Toast.makeText(this, "Presione su burbuja para probar los comandos.", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Inicie primero el servicio para ver la burbuja.", Toast.LENGTH_LONG).show()
            }
        }

        btnClearHistory.setOnClickListener {
            lifecycleScope.launch(Dispatchers.IO) {
                val db = AppDatabase.getDatabase(this@MainActivity)
                db.commandDao().clearAllHistory()
                withContext(Dispatchers.Main) {
                    reloadHistoryConsole()
                }
            }
        }
    }

    private fun toggleBackgroundService() {
        val isRunning = isServiceRunning(EdgeService::class.java)
        val serviceIntent = Intent(this, EdgeService::class.java)

        if (isRunning) {
            stopService(serviceIntent)
            txtServiceStatus.text = "Estado: Inactivo"
            btnToggleService.text = "Iniciar Servicio"
            btnToggleService.setBackgroundColor(ContextCompat.getColor(this, android.R.color.holo_blue_dark))
            Toast.makeText(this, "Servicio detenido.", Toast.LENGTH_SHORT).show()
        } else {
            // Verify all required gates
            if (!canDrawOverlays()) {
                Toast.makeText(this, "Conceda primero el permiso de superposición (Overlay).", Toast.LENGTH_LONG).show()
                return
            }
            if (EdgeAccessibilityService.instance == null) {
                Toast.makeText(this, "Active primero el Servicio de Accesibilidad.", Toast.LENGTH_LONG).show()
                return
            }
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                Toast.makeText(this, "Conceda primero el permiso del micrófono.", Toast.LENGTH_LONG).show()
                return
            }

            ContextCompat.startForegroundService(this, serviceIntent)
            txtServiceStatus.text = "Estado: Activo - Corriendo"
            btnToggleService.text = "Detener Servicio"
            btnToggleService.setBackgroundColor(ContextCompat.getColor(this, android.R.color.holo_red_dark))
            Toast.makeText(this, "Servicio Edge activo.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun loadCachedApiKey() {
        val prefs = getSharedPreferences("edge_prefs", Context.MODE_PRIVATE)
        val key = prefs.getString("mistral_key", "") ?: ""
        if (key.isNotEmpty()) {
            inputApiKey.setText(key)
        }
    }

    private fun refreshPermissionStates() {
        // Overlay check
        val overlayOk = canDrawOverlays()
        txtPermOverlayStatus.text = if (overlayOk) "Estado: Concedido" else "Estado: Pendiente"
        txtPermOverlayStatus.setTextColor(ContextCompat.getColor(this, if (overlayOk) android.R.color.holo_green_dark else android.R.color.holo_red_dark))
        btnGrantOverlay.isEnabled = !overlayOk

        // Accessibility service check
        val accessibilityOk = EdgeAccessibilityService.instance != null
        txtPermAccessibilityStatus.text = if (accessibilityOk) "Estado: Conectado" else "Estado: Desactivado"
        txtPermAccessibilityStatus.setTextColor(ContextCompat.getColor(this, if (accessibilityOk) android.R.color.holo_green_dark else android.R.color.holo_red_dark))
        btnGrantAccessibility.isEnabled = !accessibilityOk

        // Mic permission check
        val micOk = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        txtPermMicStatus.text = if (micOk) "Estado: Concedido" else "Estado: Pendiente"
        txtPermMicStatus.setTextColor(ContextCompat.getColor(this, if (micOk) android.R.color.holo_green_dark else android.R.color.holo_red_dark))
        btnGrantMic.isEnabled = !micOk

        // Service running state
        val isRunning = isServiceRunning(EdgeService::class.java)
        txtServiceStatus.text = if (isRunning) "Estado: Activo - Corriendo" else "Estado: Inactivo"
        btnToggleService.text = if (isRunning) "Detener Servicio" else "Iniciar Servicio"
        btnToggleService.setBackgroundColor(
            ContextCompat.getColor(
                this, 
                if (isRunning) android.R.color.holo_red_dark else android.R.color.holo_blue_dark
            )
        )
    }

    private fun canDrawOverlays(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.canDrawOverlays(this)
        } else {
            true
        }
    }

    private fun isServiceRunning(serviceClass: Class<*>): Boolean {
        val manager = getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        for (service in manager.getRunningServices(Integer.MAX_VALUE)) {
            if (serviceClass.name == service.service.className) {
                return true
            }
        }
        return false
    }

    private fun reloadHistoryConsole() {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val db = AppDatabase.getDatabase(this@MainActivity)
                val entries = db.commandDao().getAllHistory()
                val dateFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
                
                val sb = StringBuilder()
                if (entries.isEmpty()) {
                    sb.append("Consola vacía. Pronuncie órdenes para comenzar...")
                } else {
                    for (entry in entries) {
                        val timeStr = dateFormat.format(Date(entry.timestamp))
                        val successIndicator = if (entry.wasSuccessful) "✓" else "✗"
                        sb.append("[$timeStr] $successIndicator Prompt: \"${entry.spokenPrompt}\"\n")
                        sb.append("  ↳ Tool: ${entry.inferredTool}(${entry.toolArguments})\n")
                        sb.append("  ↳ Result: ${entry.executionResult}\n\n")
                    }
                }

                withContext(Dispatchers.Main) {
                    txtHistoryConsole.text = sb.toString()
                }
            } catch (e: Exception) {
                Log.e("MainActivity", "Handing SQLite logs failed", e)
            }
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == micRequestCode) {
            refreshPermissionStates()
        }
    }

    // Coordinated listeners to ensure real-time terminal synchronization
    override fun onStatusUpdate(status: String) {}

    override fun onTranscriptUpdate(text: String) {}

    override fun onHistoryChanged() {
        runOnUiThread {
            reloadHistoryConsole()
        }
    }
}
