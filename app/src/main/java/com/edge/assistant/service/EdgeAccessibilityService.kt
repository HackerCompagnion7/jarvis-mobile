package com.edge.assistant.service

import android.accessibilityservice.AccessibilityService
import android.util.Log
import android.view.accessibility.AccessibilityEvent

class EdgeAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        Log.i(TAG, "Edge Accessibility Engine has connected successfully.")
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Collect real-time automation metadata if required, e.g. active window focus
        event?.let {
            if (it.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                val appPackage = it.packageName?.toString() ?: ""
                Log.v(TAG, "Active App Window Switched to: $appPackage")
            }
        }
    }

    override fun onInterrupt() {
        Log.w(TAG, "Accessibility operations interrupted.")
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        Log.i(TAG, "Edge Accessibility Engine disconnected.")
        instance = null
        return super.onUnbind(intent)
    }

    companion object {
        private const val TAG = "EdgeAccessibility"
        
        @Volatile
        var instance: EdgeAccessibilityService? = null
            private set
    }
}
