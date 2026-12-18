package com.minis.aiautomationhub.script

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Событийный триггер: выполнение сценариев после загрузки устройства.
 *
 * При BOOT_COMPLETED находит все [EventTrigger] типа BOOT_COMPLETED
 * и ставит их сценарии в очередь на разовый фоновый запуск.
 *
 * Периодические расписания восстанавливаются WorkManager автоматически.
 */
class EventTriggerReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != "android.intent.action.QUICKBOOT_POWERON"
        ) {
            return
        }

        val backgroundEnabled = try {
            context.getSharedPreferences("ai_automation_hub_settings", Context.MODE_PRIVATE)
                .getBoolean("background_enabled", false)
        } catch (_: ClassCastException) {
            // Corrupt/legacy preference types must fail closed rather than crash
            // the BOOT_COMPLETED receiver and risk blocking unrelated boot handling.
            false
        }
        if (!backgroundEnabled) return

        val repository = ScriptRepository.getInstance(context)
        val scheduleManager = ScheduleManager(context)

        repository.listEventTriggers()
            .asSequence()
            .filter { it.type == EventTriggerType.BOOT_COMPLETED }
            .forEach { trigger ->
                // A stale trigger may reference a deleted workflow or background
                // execution may become unavailable between the initial check and enqueue.
                // Isolate failures per trigger so one bad entry cannot block the rest.
                runCatching { scheduleManager.runOnce(trigger.scriptId) }
            }
    }
}