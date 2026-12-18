package com.minis.aiautomationhub.script

import android.content.Context
import com.google.gson.JsonParseException
import com.google.gson.reflect.TypeToken
import java.util.UUID
import java.time.ZoneId

private val SHIFT_AUDIT_ID_PATTERN = Regex("^[A-Za-z0-9_.:-]{1,128}$")

/** Lifecycle state of a scheduled, single-step workflow edit. */
enum class ShiftStatus {
    SCHEDULED, APPLYING, APPLIED, UNDONE, CONFLICT, CANCELLED, FAILED
}

/** Explicit state machine: terminal plans cannot be silently reopened or rewritten. */
internal fun isFutureShiftSchedule(scheduledAtEpochMillis: Long, nowEpochMillis: Long): Boolean =
    nowEpochMillis > 0L && scheduledAtEpochMillis > nowEpochMillis

internal fun ShiftStatus.canTransitionTo(next: ShiftStatus): Boolean = when (this) {
    ShiftStatus.SCHEDULED -> next == ShiftStatus.APPLYING ||
        next == ShiftStatus.CONFLICT || next == ShiftStatus.CANCELLED || next == ShiftStatus.FAILED
    ShiftStatus.APPLYING -> next == ShiftStatus.APPLIED ||
        next == ShiftStatus.CONFLICT || next == ShiftStatus.FAILED
    ShiftStatus.APPLIED -> next == ShiftStatus.UNDONE
    ShiftStatus.UNDONE, ShiftStatus.CONFLICT, ShiftStatus.CANCELLED, ShiftStatus.FAILED -> false
}

/**
 * Persisted instruction for a future single-step edit.
 *
 * Replacement JSON contains only the serialized step configuration and is
 * validated again before use. Never store resolved secrets in this model.
 */
/** Append-only, secret-free lifecycle record for a scheduled workflow edit. */
data class ShiftAuditEvent(
    val eventId: String = UUID.randomUUID().toString(),
    val planId: String,
    val timestampEpochMillis: Long = System.currentTimeMillis(),
    val eventType: String,
    val fromStatus: ShiftStatus? = null,
    val toStatus: ShiftStatus? = null,
    val scheduledAtEpochMillis: Long? = null,
    val diagnosticCode: String? = null
)

data class ShiftPlan(
    val id: String = UUID.randomUUID().toString(),
    val scriptId: String,
    val targetStepId: String,
    val expectedScriptVersion: Int,
    val expectedWorkflowFingerprint: String,
    val replacementStepJson: String,
    /** Original typed step snapshot used only for guarded undo. */
    val originalStepJson: String = "",
    val scheduledAtEpochMillis: Long,
    /** The zone used to interpret/display the selected local time; epoch millis remains authoritative. */
    val timeZoneId: String = ZoneId.systemDefault().id,
    val createdAtEpochMillis: Long = System.currentTimeMillis(),
    val status: ShiftStatus = ShiftStatus.SCHEDULED,
    val lastErrorCode: String? = null,
    val appliedAtEpochMillis: Long? = null,
    /** Fingerprint of the exact saved workflow state produced by applying this plan. */
    val appliedWorkflowFingerprint: String? = null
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
        if (originalStepJson.isBlank() || originalStepJson.length > MAX_STEP_JSON_CHARS) {
            return "INVALID_ORIGINAL_STEP"
        }
        if (scheduledAtEpochMillis <= 0L || createdAtEpochMillis <= 0L) return "INVALID_TIME"
        if (runCatching { ZoneId.of(timeZoneId) }.isFailure) return "INVALID_TIME_ZONE"
        if (scheduledAtEpochMillis < createdAtEpochMillis - MAX_PAST_SKEW_MS) return "TIME_IN_PAST"
        if (lastErrorCode != null && !ERROR_PATTERN.matches(lastErrorCode)) return "INVALID_ERROR_CODE"
        if ((status == ShiftStatus.APPLIED || status == ShiftStatus.UNDONE) &&
            (appliedAtEpochMillis ?: 0L) <= 0L
        ) return "MISSING_APPLIED_TIME"
        if (status != ShiftStatus.APPLIED && status != ShiftStatus.UNDONE && appliedAtEpochMillis != null) {
            return "UNEXPECTED_APPLIED_TIME"
        }
        if ((status == ShiftStatus.APPLIED || status == ShiftStatus.UNDONE) &&
            (appliedWorkflowFingerprint == null || !FINGERPRINT_PATTERN.matches(appliedWorkflowFingerprint))
        ) return "MISSING_APPLIED_FINGERPRINT"
        if (status != ShiftStatus.APPLIED && status != ShiftStatus.UNDONE && appliedWorkflowFingerprint != null) {
            return "UNEXPECTED_APPLIED_FINGERPRINT"
        }
        if (now < 0L) return "INVALID_CLOCK"
        return null
    }

    companion object {
        private const val MAX_STEP_JSON_CHARS = 256_000
        private const val MAX_PAST_SKEW_MS = 60_000L
        private val ID_PATTERN = Regex("^[A-Za-z0-9_.:-]{1,128}$")
        internal val FINGERPRINT_PATTERN = Regex("^[a-f0-9]{64}$")
        internal val ERROR_PATTERN = Regex("^[A-Z0-9_]{1,64}$")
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

    fun getAll(): List<ShiftPlan> = synchronized(LOCK) {
        prefs.all.keys
            .filter { it.startsWith(PLAN_PREFIX) }
            .mapNotNull { key ->
                val expectedId = key.removePrefix(PLAN_PREFIX)
                // SharedPreferences may contain a legacy value of the wrong type.
                // Read inside the guarded block so one corrupt entry cannot crash
                // the entire list and prevent other scheduled plans from recovering.
                try {
                    val raw = prefs.getString(key, null) ?: return@mapNotNull null
                    val plan = gson.fromJson(raw, ShiftPlan::class.java) ?: return@mapNotNull null
                    plan.takeIf { it.id == expectedId && it.validate() == null }
                } catch (_: JsonParseException) {
                    null
                } catch (_: RuntimeException) {
                    null
                }
            }
            .sortedWith(compareBy<ShiftPlan> { it.scheduledAtEpochMillis }.thenBy { it.id })
    }

    fun get(id: String): ShiftPlan? = synchronized(LOCK) {
        getAll().firstOrNull { it.id == id }
    }

    fun create(plan: ShiftPlan, now: Long = System.currentTimeMillis()): Boolean = synchronized(LOCK) {
        // A plan created for a time already in the past must not be reported as scheduled.
        if (!isFutureShiftSchedule(plan.scheduledAtEpochMillis, now) ||
            plan.validate(now) != null || plan.status != ShiftStatus.SCHEDULED ||
            prefs.contains(PLAN_PREFIX + plan.id)
        ) return@synchronized false
        val editor = prefs.edit().putString(PLAN_PREFIX + plan.id, gson.toJson(plan))
        appendAudit(editor, plan.id, ShiftAuditEvent(planId = plan.id, eventType = "CREATED", toStatus = ShiftStatus.SCHEDULED, scheduledAtEpochMillis = plan.scheduledAtEpochMillis))
        editor.commit()
    }

    /**
     * Compare-and-set by expected status prevents duplicate workers from
     * terminalizing or overwriting a plan that another worker already handled.
     */
    fun transition(
        id: String,
        expectedStatus: ShiftStatus,
        nextStatus: ShiftStatus,
        errorCode: String? = null,
        appliedAtEpochMillis: Long? = null,
        appliedWorkflowFingerprint: String? = null
    ): Boolean = synchronized(LOCK) {
        val current = get(id) ?: return@synchronized false
        if (current.status != expectedStatus || !expectedStatus.canTransitionTo(nextStatus)) return@synchronized false
        // Applied state is meaningful only with a timestamp; error states need a
        // stable, non-secret diagnostic code. Never persist exception text here.
        if (nextStatus == ShiftStatus.APPLIED &&
            ((appliedAtEpochMillis ?: 0L) <= 0L ||
                appliedWorkflowFingerprint == null ||
                !ShiftPlan.FINGERPRINT_PATTERN.matches(appliedWorkflowFingerprint))
        ) return@synchronized false
        if ((nextStatus == ShiftStatus.CONFLICT || nextStatus == ShiftStatus.FAILED) &&
            (errorCode == null || !ShiftPlan.ERROR_PATTERN.matches(errorCode))
        ) return@synchronized false
        if (nextStatus != ShiftStatus.CONFLICT && nextStatus != ShiftStatus.FAILED && errorCode != null) return@synchronized false
        val updated = current.copy(
            status = nextStatus,
            lastErrorCode = errorCode,
            appliedAtEpochMillis = when (nextStatus) {
                ShiftStatus.APPLIED -> appliedAtEpochMillis
                ShiftStatus.UNDONE -> current.appliedAtEpochMillis
                else -> null
            },
            appliedWorkflowFingerprint = if (nextStatus == ShiftStatus.APPLIED) {
                appliedWorkflowFingerprint
            } else current.appliedWorkflowFingerprint
        )
        if (updated.validate() != null) return@synchronized false
        val editor = prefs.edit().putString(PLAN_PREFIX + id, gson.toJson(updated))
        appendAudit(editor, id, ShiftAuditEvent(planId = id, eventType = "STATUS_TRANSITION", fromStatus = current.status, toStatus = nextStatus, scheduledAtEpochMillis = current.scheduledAtEpochMillis, diagnosticCode = errorCode))
        editor.commit()
    }

    fun claimIfDue(id: String, now: Long = System.currentTimeMillis()): ShiftPlan? = synchronized(LOCK) {
        val current = get(id) ?: return@synchronized null
        if (current.status != ShiftStatus.SCHEDULED || current.scheduledAtEpochMillis > now) return@synchronized null
        val claimed = current.copy(status = ShiftStatus.APPLYING, lastErrorCode = null, appliedAtEpochMillis = null)
        if (claimed.validate(now) != null) return@synchronized null
        val editor = prefs.edit().putString(PLAN_PREFIX + id, gson.toJson(claimed))
        appendAudit(editor, id, ShiftAuditEvent(planId = id, eventType = "CLAIMED", fromStatus = ShiftStatus.SCHEDULED, toStatus = ShiftStatus.APPLYING, scheduledAtEpochMillis = current.scheduledAtEpochMillis))
        if (!editor.commit()) return@synchronized null
        claimed
    }

    fun reschedule(id: String, newTimeMillis: Long, now: Long = System.currentTimeMillis()): Boolean = synchronized(LOCK) {
        val current = get(id) ?: return@synchronized false
        if (current.status != ShiftStatus.SCHEDULED || newTimeMillis <= now) return@synchronized false
        val updated = current.copy(
            scheduledAtEpochMillis = newTimeMillis,
            lastErrorCode = null,
            appliedAtEpochMillis = null
        )
        if (updated.validate(now) != null) return@synchronized false
        val editor = prefs.edit().putString(PLAN_PREFIX + id, gson.toJson(updated))
        appendAudit(editor, id, ShiftAuditEvent(planId = id, eventType = "RESCHEDULED", fromStatus = current.status, toStatus = updated.status, scheduledAtEpochMillis = newTimeMillis))
        editor.commit()
    }

    fun deleteTerminal(id: String): Boolean = synchronized(LOCK) {
        val current = get(id) ?: return@synchronized false
        if (current.status == ShiftStatus.SCHEDULED || current.status == ShiftStatus.APPLYING) return@synchronized false
        val editor = prefs.edit().remove(PLAN_PREFIX + id)
        appendAudit(editor, id, ShiftAuditEvent(planId = id, eventType = "PLAN_DELETED", fromStatus = current.status, scheduledAtEpochMillis = current.scheduledAtEpochMillis))
        editor.commit()
    }

    /** Read audit events in chronological order; payloads and secret values are never stored. */
    fun getAuditTrail(id: String): List<ShiftAuditEvent> = synchronized(LOCK) {
        if (!SHIFT_AUDIT_ID_PATTERN.matches(id)) return@synchronized emptyList()
        try {
            val raw = prefs.getString(AUDIT_PREFIX + id, null) ?: return@synchronized emptyList()
            val type = object : TypeToken<List<ShiftAuditEvent>>() {}.type
            (gson.fromJson<List<ShiftAuditEvent>>(raw, type) ?: emptyList())
                .filter { it.planId == id && it.eventId.isNotBlank() && it.eventType.matches(EVENT_PATTERN) }
                .sortedWith(compareBy<ShiftAuditEvent> { it.timestampEpochMillis }.thenBy { it.eventId })
        } catch (_: RuntimeException) {
            emptyList()
        }
    }

    private fun appendAudit(editor: android.content.SharedPreferences.Editor, id: String, event: ShiftAuditEvent) {
        val existing = try {
            val raw = prefs.getString(AUDIT_PREFIX + id, null)
            val type = object : TypeToken<List<ShiftAuditEvent>>() {}.type
            if (raw == null) emptyList() else (gson.fromJson<List<ShiftAuditEvent>>(raw, type) ?: emptyList())
        } catch (_: RuntimeException) { emptyList() }
        val safeEvent = event.copy(
            eventType = event.eventType.takeIf { EVENT_PATTERN.matches(it) } ?: "UNKNOWN",
            diagnosticCode = event.diagnosticCode?.takeIf { ShiftPlan.ERROR_PATTERN.matches(it) }
        )
        editor.putString(AUDIT_PREFIX + id, gson.toJson(existing.filter { it.planId == id } + safeEvent))
    }

    companion object {
        private const val PREFS_NAME = "ai_automation_hub_shift_plans"
        private const val PLAN_PREFIX = "shift_plan_"
        private const val AUDIT_PREFIX = "shift_audit_"
        private val ID_PATTERN = Regex("^[A-Za-z0-9_.:-]{1,128}$")
        private val EVENT_PATTERN = Regex("^[A-Z_]{1,64}$")
        private val LOCK = ShiftPlanRepository::class.java
    }
}
