package com.minis.aiautomationhub.workspace

import android.app.Service
import android.content.Intent
import android.os.IBinder

/** Receives Termux's one-shot result PendingIntent; never exported to arbitrary callers. */
class TermuxCommandResultService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val id = intent?.getStringExtra(EXTRA_EXECUTION_ID)
        val bundle = intent?.getBundleExtra(TermuxExternalBackend.TERMUX_RESULT_BUNDLE)
        if (id != null) TermuxCommandResultRegistry.complete(id, termuxOutcomeFromBundle(bundle))
        stopSelf(startId)
        return START_NOT_STICKY
    }

    companion object {
        const val EXTRA_EXECUTION_ID = "com.minis.aiautomationhub.termux.EXECUTION_ID"
    }
}
