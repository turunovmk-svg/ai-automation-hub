package com.minis.aiautomationhub.script

import android.content.Context
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit

/**
 * Durable scheduler for "Сдвиг". WorkManager delivery is best-effort: Android
 * Doze, reboot, and process scheduling can delay execution beyond the target time.
 * Applying a shift edits the saved workflow only; it never runs that workflow.
 */
class ShiftScheduler(context: Context) {
    private val appContext = context.applicationContext
    private val workManager = WorkManager.getInstance(appContext)
    private val plans = ShiftPlanRepository(appContext)

    /** Enqueue a plan that has already been committed by ShiftPlanRepository.create. */
    fun schedule(planId: String): Boolean {
        val plan = plans.get(planId) ?: return false
        if (plan.status != ShiftStatus.SCHEDULED && plan.status != ShiftStatus.APPLYING) return false
        val delay = if (plan.status == ShiftStatus.APPLYING) 0L
            else (plan.scheduledAtEpochMillis - System.currentTimeMillis()).coerceAtLeast(0L)
        val request = OneTimeWorkRequestBuilder<ShiftApplyWorker>()
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setInputData(workDataOf(ShiftApplyWorker.KEY_PLAN_ID to plan.id))
            .addTag(WORK_TAG)
            .build()
        workManager.enqueueUniqueWork(workName(plan.id), ExistingWorkPolicy.REPLACE, request)
        return true
    }

    /**
     * Re-enqueue persisted plans on app startup. WorkManager persists enqueued work
     * across ordinary reboots, while this also recovers the narrow crash window
     * between committing a plan and enqueueing its request.
     */
    fun scheduleAllPending(): Int = plans.getAll()
        .asSequence()
        .filter { it.status == ShiftStatus.SCHEDULED || it.status == ShiftStatus.APPLYING }
        .count { schedule(it.id) }

    /** Cancel only a plan that has not been claimed by a worker. */
    fun cancel(planId: String): Boolean {
        if (!plans.transition(planId, ShiftStatus.SCHEDULED, ShiftStatus.CANCELLED)) return false
        workManager.cancelUniqueWork(workName(planId))
        return true
    }

    /** Reschedule storage first, then replace the old WorkManager request. */
    fun reschedule(planId: String, newTimeMillis: Long): Boolean {
        if (!plans.reschedule(planId, newTimeMillis)) return false
        workManager.cancelUniqueWork(workName(planId))
        return schedule(planId)
    }

    companion object {
        private const val WORK_TAG = "ai_automation_hub_shift_work"
        internal fun workName(planId: String) = "shift_$planId"
    }
}

/**
 * Idempotent worker. The script update and its marker share one preferences
 * commit; if the process dies before the plan becomes APPLIED, a retry recovers
 * from that marker instead of applying the edit twice.
 */
class ShiftApplyWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val planId = inputData.getString(KEY_PLAN_ID) ?: return Result.failure()
        val plans = ShiftPlanRepository(applicationContext)
        val scripts = ScriptRepository.getInstance(applicationContext)
        var plan = plans.get(planId) ?: return Result.failure()

        when (plan.status) {
            ShiftStatus.APPLIED, ShiftStatus.UNDONE, ShiftStatus.CONFLICT, ShiftStatus.CANCELLED, ShiftStatus.FAILED ->
                return Result.success()
            ShiftStatus.SCHEDULED -> {
                // Atomically check the due time and claim the plan. A concurrent
                // reschedule cannot be raced by a worker that read an older time.
                plan = plans.claimIfDue(plan.id) ?: return Result.retry()
            }
            ShiftStatus.APPLYING -> Unit
        }

        if (scripts.wasShiftApplied(plan.id, plan.scriptId)) {
            val currentScript = scripts.getScriptById(plan.scriptId) ?: return Result.retry()
            if (!matchesAppliedShift(plan, currentScript)) {
                val finalized = plans.transition(
                    plan.id, ShiftStatus.APPLYING, ShiftStatus.CONFLICT,
                    errorCode = "APPLIED_STATE_CHANGED"
                )
                if (finalized) notifyShiftResult(applicationContext, plan, ShiftStatus.CONFLICT)
                return if (finalized) Result.success() else Result.retry()
            }
            val finalized = plans.transition(
                plan.id,
                ShiftStatus.APPLYING,
                ShiftStatus.APPLIED,
                appliedAtEpochMillis = System.currentTimeMillis(),
                appliedWorkflowFingerprint = workflowFingerprint(currentScript)
            )
            if (finalized) notifyShiftResult(applicationContext, plan, ShiftStatus.APPLIED)
            return if (finalized) Result.success() else Result.retry()
        }

        return when (val outcome = scripts.applyShiftPlan(plan)) {
            is ShiftPersistenceResult.Applied -> {
                // Fingerprint the persisted/read-back model, not only the in-memory object.
                val savedScript = scripts.getScriptById(plan.scriptId) ?: return Result.retry()
                if (!matchesAppliedShift(plan, savedScript)) {
                    val finalized = plans.transition(
                        plan.id, ShiftStatus.APPLYING, ShiftStatus.CONFLICT,
                        errorCode = "APPLIED_STATE_CHANGED"
                    )
                    if (finalized) notifyShiftResult(applicationContext, plan, ShiftStatus.CONFLICT)
                    return if (finalized) Result.success() else Result.retry()
                }
                val finalized = plans.transition(
                    plan.id,
                    ShiftStatus.APPLYING,
                    ShiftStatus.APPLIED,
                    appliedAtEpochMillis = System.currentTimeMillis(),
                    appliedWorkflowFingerprint = workflowFingerprint(savedScript)
                )
                if (finalized) notifyShiftResult(applicationContext, plan, ShiftStatus.APPLIED)
                if (finalized) Result.success() else Result.retry()
            }
            ShiftPersistenceResult.AlreadyApplied -> {
                val currentScript = scripts.getScriptById(plan.scriptId) ?: return Result.retry()
                if (!matchesAppliedShift(plan, currentScript)) {
                    val finalized = plans.transition(
                        plan.id, ShiftStatus.APPLYING, ShiftStatus.CONFLICT,
                        errorCode = "APPLIED_STATE_CHANGED"
                    )
                    if (finalized) notifyShiftResult(applicationContext, plan, ShiftStatus.CONFLICT)
                    return if (finalized) Result.success() else Result.retry()
                }
                val finalized = plans.transition(
                    plan.id,
                    ShiftStatus.APPLYING,
                    ShiftStatus.APPLIED,
                    appliedAtEpochMillis = System.currentTimeMillis(),
                    appliedWorkflowFingerprint = workflowFingerprint(currentScript)
                )
                if (finalized) notifyShiftResult(applicationContext, plan, ShiftStatus.APPLIED)
                if (finalized) Result.success() else Result.retry()
            }
            is ShiftPersistenceResult.Conflict -> {
                val finalized = plans.transition(
                    plan.id,
                    ShiftStatus.APPLYING,
                    ShiftStatus.CONFLICT,
                    errorCode = outcome.code.take(64).uppercase().replace(Regex("[^A-Z0-9_]"), "_")
                )
                if (finalized) notifyShiftResult(applicationContext, plan, ShiftStatus.CONFLICT)
                if (finalized) Result.success() else Result.retry()
            }
            ShiftPersistenceResult.PersistenceFailure -> Result.retry()
        }
    }

    companion object {
        const val KEY_PLAN_ID = "shift_plan_id"
    }
}



/**
 * The idempotency marker proves that a write happened, but not that the workflow
 * still contains that write. Never report APPLIED after a later edit replaced it.
 */
internal fun matchesAppliedShift(plan: ShiftPlan, script: ScriptDefinition): Boolean {
    if (script.id != plan.scriptId || plan.expectedScriptVersion == Int.MAX_VALUE ||
        script.version != plan.expectedScriptVersion + 1
    ) return false
    val current = ShiftStepEditor.findUniqueStep(script.steps, plan.targetStepId) ?: return false
    val replacement = try {
        ModelGson.gson.fromJson(plan.replacementStepJson, ScriptStep::class.java)
    } catch (_: Exception) { null } ?: return false
    return current == replacement && replacement.id == plan.targetStepId
}

/** Status-only notification: never include workflow payloads, step contents, or secrets. */
private fun notifyShiftResult(context: Context, plan: ShiftPlan, status: ShiftStatus) {
    runCatching {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channelId = "ai_automation_hub_shift_status"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(channelId, "Сдвиг", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Результаты запланированных изменений сценариев"
                }
            )
        }
        val (title, message) = when (status) {
            ShiftStatus.APPLIED -> "Сдвиг применён" to "Изменён один шаг сохранённого сценария."
            ShiftStatus.CONFLICT -> "Конфликт сдвига" to "Сценарий изменился. Запланированное изменение не перезаписало его."
            ShiftStatus.FAILED -> "Сдвиг не выполнен" to "Проверьте состояние запланированного изменения в приложении."
            else -> return@runCatching
        }
        val notification = Notification.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(message)
            .setAutoCancel(true)
            .build()
        manager.notify((plan.id.hashCode() and 0x7fffffff), notification)
    }
}
