package com.edge.assistant

import android.app.Application
import android.util.Log
import com.edge.assistant.data.AppDatabase

/**
 * Custom Application class for Edge Assistant.
 * Initialises app-scoped components, singletons, and logs bootstrap lifecycle.
 */
class EdgeApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        Log.i(TAG, "Edge Assistant Engine bootstrapping...")
        
        // Initialise persistent Room database
        database = AppDatabase.getDatabase(this)
        
        instance = this
        Log.i(TAG, "Edge Assistant boot completed successfully.")
    }

    companion object {
        private const val TAG = "EdgeApplication"
        
        lateinit var instance: EdgeApplication
            private set
            
        lateinit var database: AppDatabase
            private set
    }
}
