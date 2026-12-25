package com.resigate.node

import android.app.Application
import android.content.Context

class NodeApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try {
                val sw = java.io.StringWriter()
                e.printStackTrace(java.io.PrintWriter(sw))
                getSharedPreferences("resigate_node", Context.MODE_PRIVATE)
                    .edit().putString("last_crash", sw.toString().take(8000)).commit()
            } catch (_: Exception) {
            }
            previous?.uncaughtException(t, e)
        }
    }
}
