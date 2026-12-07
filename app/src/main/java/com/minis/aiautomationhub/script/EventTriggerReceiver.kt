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

        val repository = ScriptRepository.getInstance(context)
        val scheduleManager = ScheduleManager(context)

        repository.listEventTriggers()
            .filter { it.type == EventTriggerType.BOOT_COMPLETED }
            .forEach { trigger ->
                scheduleManager.runOnce(trigger.scriptId)
            }
    }
}