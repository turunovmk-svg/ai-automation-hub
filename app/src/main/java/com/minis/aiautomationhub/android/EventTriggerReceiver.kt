package com.minis.aiautomationhub.android

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.minis.aiautomationhub.script.EventTriggerType
import com.minis.aiautomationhub.script.LOCK_TTL_MS
import com.minis.aiautomationhub.script.ScriptRepository
import com.minis.aiautomationhub.script.ScriptRunnerWorker
import com.minis.aiautomationhub.script.TriggerEvent
import com.minis.aiautomationhub.ui.uniqueWorkName
import java.util.UUID

/**
 * Принимает локальные системные события и ставит в очередь WorkManager
 * сценарии, привязанные к ним через [com.minis.aiautomationhub.script.EventTrigger].
 *
 * Поддерживаемые события: BOOT_COMPLETED, PACKAGE_ADDED, PACKAGE_REMOVED.
 * Каждая постановка защищена SQLite-блокировкой (пропуск, если сценарий уже
 * выполняется) и unique-именем работы (ExistingWorkPolicy.KEEP) — дублей нет.
 */
class EventTriggerReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val event = when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED -> TriggerEvent(EventTriggerType.BOOT_COMPLETED)
            Intent.ACTION_PACKAGE_ADDED -> {
                // Обновление пакета (EXTRA_REPLACING) — не считаем новым событием установки.
                if (intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return
                val pkg = intent.data?.schemeSpecificPart ?: return
                TriggerEvent(EventTriggerType.PACKAGE_ADDED, pkg)
            }
            Intent.ACTION_PACKAGE_REMOVED -> {
                if (intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return
                val pkg = intent.data?.schemeSpecificPart ?: return
                TriggerEvent(EventTriggerType.PACKAGE_REMOVED, pkg)
            }
            else -> return
        }

        val repository = ScriptRepository.getInstance(context)
        val triggers = repository.eventTriggersMatching(event)
        if (triggers.isEmpty()) return

        val workManager = WorkManager.getInstance(context)
        for (trigger in triggers) {
            // Блокировка от параллельного запуска; если занята — пропускаем.
            val ownerId = UUID.randomUUID().toString()
            if (!repository.acquireScriptLock(trigger.scriptId, ownerId, LOCK_TTL_MS)) {
                continue
            }
            val data = Data.Builder()
                .putString(ScriptRunnerWorker.KEY_SCRIPT_ID, trigger.scriptId)
                .putString(ScriptRunnerWorker.KEY_OWNER_ID, ownerId)
                .build()
            val request = OneTimeWorkRequestBuilder<ScriptRunnerWorker>()
                .setInputData(data)
                .build()
            workManager.enqueueUniqueWork(
                uniqueWorkName(trigger.scriptId),
                ExistingWorkPolicy.KEEP,
                request
            )
        }
    }
}
