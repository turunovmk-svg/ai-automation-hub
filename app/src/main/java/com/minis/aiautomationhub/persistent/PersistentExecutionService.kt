package com.minis.aiautomationhub.persistent

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Gives explicitly accepted Persistent Mode work foreground-service priority while it runs.
 * Android can still terminate the process; durable startup reconciliation then requires
 * explicit recovery and never replays an ambiguous side effect automatically.
 */
class PersistentExecutionService : Service() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var startedAtEpochMs: Long = 0L
    @Volatile private var monitorStarted = false

    override fun onCreate() {
        super.onCreate()
        startedAtEpochMs = System.currentTimeMillis()
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // ACTION_START is sent before an explicit new/resumed run. Reconcile only when
        // Android restarts a sticky service without its original Intent; reconciling on every
        // ACTION_START would incorrectly mark a live RUNNING/PAUSED task as interrupted.
        if (!tryReconcilePersistentServiceStart(intent?.action) {
                PersistentTaskRecoveryBootstrap.reconcile(applicationContext)
            }) {
            // A sticky restart must not continue as if recovery succeeded when durable
            // reconciliation failed. Stop this service instance; a later app/runtime start
            // can retry recovery, while the durable task remains non-executable meanwhile.
            stopSelf(startId)
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_STOP) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        if ((intent?.action == ACTION_START || intent == null) && !monitorStarted) {
            monitorStarted = true
            serviceScope.launch {
                while (isActive) {
                    val now = System.currentTimeMillis()
                    val result = PersistentTaskCoordinator.from(applicationContext).list()
                    when (result) {
                        is PersistentTaskStoreResult.Failure -> {
                            // Keep the foreground protection on storage failure; do not
                            // assume there are no active tasks when durable state is unreadable.
                        }
                        is PersistentTaskStoreResult.Success -> {
                            if (!shouldKeepPersistentExecutionForeground(result.tasks, now) &&
                                now - startedAtEpochMs >= START_GRACE_MS
                            ) {
                                stopSelf()
                                break
                            }
                        }
                    }
                    delay(POLL_INTERVAL_MS)
                }
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Persistent Mode", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Показывает, когда выполняется принятый сценарий"
                }
            )
        }
    }

    private fun buildNotification(): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle("AI Automation Hub")
            .setContentText("Persistent Mode: проверка состояния выполнения")
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()

    companion object {
        const val ACTION_START = "com.minis.aiautomationhub.persistent.START"
        const val ACTION_STOP = "com.minis.aiautomationhub.persistent.STOP"
        private const val CHANNEL_ID = "persistent_execution"
        private const val NOTIFICATION_ID = 4202
        private const val START_GRACE_MS = 15_000L
        private const val POLL_INTERVAL_MS = 1_000L

        fun start(context: Context) {
            val intent = Intent(context, PersistentExecutionService::class.java).setAction(ACTION_START)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }
}

internal fun shouldKeepPersistentExecutionForeground(
    tasks: List<PersistentTaskSnapshot>,
    nowEpochMs: Long
): Boolean = tasks.any { task ->
    task.state in setOf(PersistentTaskState.RUNNING, PersistentTaskState.PAUSE_REQUESTED) &&
        nowEpochMs < task.limits.deadlineAtEpochMs
}


/** Only a sticky restart without its original Intent proves that the prior process may be gone. */
internal fun shouldReconcilePersistentServiceStart(intentAction: String?): Boolean =
    intentAction == null

/**
 * Never silently treat failed durable recovery as success. For ordinary explicit starts no
 * reconciliation is needed; for sticky restarts, callers must stop execution if this returns
 * false so stale RUNNING state cannot be mistaken for a live worker.
 */
internal fun tryReconcilePersistentServiceStart(
    intentAction: String?,
    reconcile: () -> Unit
): Boolean {
    if (!shouldReconcilePersistentServiceStart(intentAction)) return true
    return try {
        reconcile()
        true
    } catch (_: Exception) {
        false
    }
}

/** Convert Android foreground-service start failures into a fail-closed decision. */
internal fun tryStartPersistentExecutionService(start: () -> Unit): Boolean =
    try {
        start()
        true
    } catch (_: Exception) {
        false
    }

