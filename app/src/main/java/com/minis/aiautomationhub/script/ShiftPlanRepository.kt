package com.minis.aiautomationhub.script

import android.content.Context
import com.google.gson.JsonParseException
import java.util.UUID

/** Lifecycle state of a scheduled, single-step workflow edit. */
enum class ShiftStatus {
    SCHEDULED, APPLYING, APPLIED, CONFLICT, CANCELLED, FAILED
}

/** Explicit state machine: terminal plans cannot be silently reopened or rewritten. */
internal fun isFutureShiftSchedule(scheduledAtEpochMillis: Long, nowEpochMillis: Long): Boolean =
    nowEpochMillis > 0L && scheduledAtEpochMillis > nowEpochMillis

internal fun ShiftStatus.canTransitionTo(next: ShiftStatus): Boolean = when (this) {
    ShiftStatus.SCHEDULED -> next == ShiftStatus.APPLYING ||
        next == ShiftStatus.CONFLICT || next == ShiftStatus.CANCELLED || next == ShiftStatus.FAILED
    ShiftStatus.APPLYING -> next == ShiftStatus.APPLIED ||
        next == ShiftStatus.CONFLICT || next == ShiftStatus.FAILED
    ShiftStatus.APPLIED, ShiftStatus.CONFLICT, ShiftStatus.CANCELLED, ShiftStatus.FAILED -> false
}

/**
 * Persisted instruction for a future single-step edit.
 *
 * Replacement JSON contains only the serialized step configuration and is
 * validated again before use. Never store resolved secrets in this model.
 */
data class ShiftPlan(
    val id: String = UUID.randomUUID().toString(),
    val scriptId: String,
    val targetStepId: String,
    val expectedScriptVersion: Int,
    val expectedWorkflowFingerprint: String,
    val replacementStepJson: String,
    val scheduledAtEpochMillis: Long,
    val createdAtEpochMillis: Long = System.currentTimeMillis(),
    val status: ShiftStatus = ShiftStatus.SCHEDULED,
    val lastErrorCode: String? = null,
    val appliedAtEpochMillis: Long? = null
) {
    fun validate(now: Long = System.currentTimeMillis()): String? {
        if (!ID_PATTERN.matches(id) || !ID_PATTERN.matches(scriptId) || !ID_PATTERN.matches(targetStepId)) {
            return "INVALID_ID"
        }
        if (expectedScriptVersion < 1) return "INVALID_SCRIPT_VERSION"
        if (!FINGERPRINT_PATTERN.matches(expectedWorkflowFingerprint)) return "INVALID_FINGERPRINT"
        if (replacementStepJson.isBlank() || replacementStepJson.length > MAX_STEP_JSON_CHARS) {
            return "INVALID_REPLACEMENT"
        }
        if (scheduledAtEpochMillis <= 0L || createdAtEpochMillis <= 0L) return "INVALID_TIME"
        if (scheduledAtEpochMillis < createdAtEpochMillis - MAX_PAST_SKEW_MS) return "TIME_IN_PAST"
        if (lastErrorCode != null && !ERROR_PATTERN.matches(lastErrorCode)) return "INVALID_ERROR_CODE"
        if (status == ShiftStatus.APPLIED && (appliedAtEpochMillis ?: 0L) <= 0L) return "MISSING_APPLIED_TIME"
        if (status != ShiftStatus.APPLIED && appliedAtEpochMillis != null) return "UNEXPECTED_APPLIED_TIME"
        if (now < 0L) return "INVALID_CLOCK"
        return null
    }

    companion object {
        private const val MAX_STEP_JSON_CHARS = 256_000
        private const val MAX_PAST_SKEW_MS = 60_000L
        private val ID_PATTERN = Regex("^[A-Za-z0-9_.:-]{1,128}$")
        private val FINGERPRINT_PATTERN = Regex("^[a-f0-9]{64}$")
        private val ERROR_PATTERN = Regex("^[A-Z0-9_]{1,64}$")
    }
}

/**
 * Durable local plan store. Each plan is committed synchronously so a caller
 * can report persistence failure instead of showing a false "scheduled" state.
 * Scheduling is intentionally owned by ShiftScheduler, not this repository.
 */
class ShiftPlanRepository(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val gson = ModelGson.gson

    @Synchronized
    fun getAll(): List<ShiftPlan> = prefs.all.keys
        .filter { it.startsWith(PLAN_PREFIX) }
        .mapNotNull { key ->
            val expectedId = key.removePrefix(PLAN_PREFIX)
            val raw = prefs.getString(key, null) ?: return@mapNotNull null
            try {
                val plan = gson.fromJson(raw, ShiftPlan::class.java) ?: return@mapNotNull null
                plan.takeIf { it.id == expectedId && it.validate() == null }
            } catch (_: JsonParseException) {
                null
            } catch (_: RuntimeException) {
                null
            }
        }
        .sortedWith(compareBy<ShiftPlan> { it.scheduledAtEpochMillis }.thenBy { it.id })

    fun get(id: String): ShiftPlan? = getAll().firstOrNull { it.id == id }

    @Synchronized
    fun create(plan: ShiftPlan, now: Long = System.currentTimeMillis()): Boolean {
        // A plan created for a time already in the past must not be reported as scheduled.
        if (!isFutureShiftSchedule(plan.scheduledAtEpochMillis, now) ||
            plan.validate(now) != null || plan.status != ShiftStatus.SCHEDULED ||
            prefs.contains(PLAN_PREFIX + plan.id)
        ) return false
        return prefs.edit().putString(PLAN_PREFIX + plan.id, gson.toJson(plan)).commit()
    }

    /**
     * Compare-and-set by expected status prevents duplicate workers from
     * terminalizing or overwriting a plan that another worker already handled.
     */
    @Synchronized
    fun transition(
        id: String,
        expectedStatus: ShiftStatus,
        nextStatus: ShiftStatus,
        errorCode: String? = null,
        appliedAtEpochMillis: Long? = null
    ): Boolean {
        val current = get(id) ?: return false
        if (current.status != expectedStatus || !expectedStatus.canTransitionTo(nextStatus)) return false
        // Applied state is meaningful only with a timestamp; error states need a
        // stable, non-secret diagnostic code. Never persist exception text here.
        if (nextStatus == ShiftStatus.APPLIED && (appliedAtEpochMillis ?: 0L) <= 0L) return false
        if ((nextStatus == ShiftStatus.CONFLICT || nextStatus == ShiftStatus.FAILED) &&
            (errorCode == null || !ERROR_CODE_PATTERN.matches(errorCode))
        ) return false
        if (nextStatus != ShiftStatus.CONFLICT && nextStatus != ShiftStatus.FAILED && errorCode != null) return false
        val updated = current.copy(
            status = nextStatus,
            lastErrorCode = errorCode,
            appliedAtEpochMillis = if (nextStatus == ShiftStatus.APPLIED) appliedAtEpochMillis else null
        )
        if (updated.validate() != null) return false
        return prefs.edit().putString(PLAN_PREFIX + id, gson.toJson(updated)).commit()
    }

    @Synchronized
    fun reschedule(id: String, newTimeMillis: Long, now: Long = System.currentTimeMillis()): Boolean {
        val current = get(id) ?: return false
        if (current.status != ShiftStatus.SCHEDULED || newTimeMillis <= now) return false
        val updated = current.copy(
            scheduledAtEpochMillis = newTimeMillis,
            lastErrorCode = null,
            appliedAtEpochMillis = null
        )
        if (updated.validate(now) != null) return false
        return prefs.edit().putString(PLAN_PREFIX + id, gson.toJson(updated)).commit()
    }

    @Synchronized
    fun deleteTerminal(id: String): Boolean {
        val current = get(id) ?: return false
        if (current.status == ShiftStatus.SCHEDULED || current.status == ShiftStatus.APPLYING) return false
        return prefs.edit().remove(PLAN_PREFIX + id).commit()
    }

    companion object {
        private const val PREFS_NAME = "ai_automation_hub_shift_plans"
        private const val PLAN_PREFIX = "shift_plan_"
        private val ERROR_CODE_PATTERN = Regex("^[A-Z0-9_]{1,64}$")
    }
}
