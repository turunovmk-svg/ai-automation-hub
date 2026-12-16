package com.minis.aiautomationhub.script

import android.content.Context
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
        if (plan.status != ShiftStatus.SCHEDULED) return false
        val delay = (plan.scheduledAtEpochMillis - System.currentTimeMillis()).coerceAtLeast(0L)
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
        .filter { it.status == ShiftStatus.SCHEDULED }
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
            ShiftStatus.APPLIED, ShiftStatus.CONFLICT, ShiftStatus.CANCELLED, ShiftStatus.FAILED ->
                return Result.success()
            ShiftStatus.SCHEDULED -> {
                if (System.currentTimeMillis() < plan.scheduledAtEpochMillis) return Result.retry()
                if (!plans.transition(plan.id, ShiftStatus.SCHEDULED, ShiftStatus.APPLYING)) {
                    return Result.retry()
                }
                plan = plans.get(plan.id) ?: return Result.retry()
            }
            ShiftStatus.APPLYING -> Unit
        }

        if (scripts.wasShiftApplied(plan.id, plan.scriptId)) {
            return if (plans.transition(
                    plan.id,
                    ShiftStatus.APPLYING,
                    ShiftStatus.APPLIED,
                    appliedAtEpochMillis = System.currentTimeMillis()
                )
            ) Result.success() else Result.retry()
        }

        return when (val outcome = scripts.applyShiftPlan(plan)) {
            is ShiftPersistenceResult.Applied, ShiftPersistenceResult.AlreadyApplied -> {
                if (plans.transition(
                        plan.id,
                        ShiftStatus.APPLYING,
                        ShiftStatus.APPLIED,
                        appliedAtEpochMillis = System.currentTimeMillis()
                    )
                ) Result.success() else Result.retry()
            }
            is ShiftPersistenceResult.Conflict -> {
                if (plans.transition(
                        plan.id,
                        ShiftStatus.APPLYING,
                        ShiftStatus.CONFLICT,
                        errorCode = outcome.code.take(64).uppercase().replace(Regex("[^A-Z0-9_]"), "_")
                    )
                ) Result.success() else Result.retry()
            }
            ShiftPersistenceResult.PersistenceFailure -> Result.retry()
        }
    }

    companion object {
        const val KEY_PLAN_ID = "shift_plan_id"
    }
}
