# ADR: Persistent Context Engine for AI Automation Hub

## Context
The Persistent Context Engine (PCE) is a new in-app data layer that persists structured knowledge across sessions, enabling:
- Relevant context retrieval for AI tasks within token budgets
- Operational task state tracking (what we're doing, blockers, next steps)
- Episodic event logging (what happened, when, results)
- Semantic project knowledge (architecture decisions, patterns, anti-patterns)
- Skills & Procedures (verified workflows, macro-recipes)
- Identity & Rules (system prompts, constraints)

This ADR follows the existing project patterns: schema versioning via StorageSchemaManager, SQLite-backed stores via ScriptRepository/SqliteScriptStore, security via AndroidSecretStore/SecurePreferences, and the existing storage layer via DataStorageManager.

## Decision: Implementation Approach

### 1. Use existing storage infrastructure instead of creating a new one
- **DataStore**: `com.minis.aiautomationhub.storage.DataStorageManager` — already handles schema versioning, migrations, backup/restore, export/import, integrity checks
- **SQLite pattern**: `ScriptRepository` + `SqliteScriptStore` — reusable pattern for CRUD + dedup
- **Security**: `AndroidSecretStore` + `SecurePreferences` — existing secrets handling
- **Namespace**: `com.minis.aiautomationhub.context` — follow existing package conventions

### 2. Six layers design (as specified)
Each layer has a specific role and data model:

#### Layer 1: Identity & Rules (`IdentityLayer`)
- Stable instructions, constraints, system rules
- Source: system prompts, architectural decisions
- Versioned: `IdentityRecord(version, rules, effectiveFrom, effectiveUntil, source, isActive)`
- Rules have `confidence` and `reviewCondition`

#### Layer 2: Semantic Project Knowledge (`KnowledgeLayer`)
- Project architecture, solutions, anti-patterns
- Types: `DecisionRecord`, `AntiPatternRecord`, `ArchitectureNote`, `ComponentSpec`
- Each has: `title, content, author, date, confidence, relatedLinks, tags, version`
- Searchable by tags, relatedLinks, content (simple keyword matching)

#### Layer 3: Operational Task State (`TaskStateLayer`)
- Current tasks, stages, blockers, next actions
- `TaskRecord(state, stage, blockers, nextActions, startedAt, updatedAt, contextRecordIds, confidence)`
- `Stage` enum: `PLANNING`, `EXECUTING`, `BLOCKED`, `COMPLETING`, `COMPLETED`, `CANCELLED`
- Linkable to ContextRecord IDs from other layers

#### Layer 4: Episodic Event Log (`EventLogLayer`)
- Chronology of events, results, changes
- `EventRecord(eventType, title, description, date, outcome, relatedRecordIds, author, source, confidence)`
- `eventType`: `TASK_STARTED`, `TASK_COMPLETED`, `TASK_BLOCKED`, `TASK_CANCELLED`, `MODEL_SWITCH`, `CONTEXT_COMPILED`, `ERROR`, `MIGRATION`
- Links to ContextRecord IDs from all layers

#### Layer 5: Linked/Searchable Knowledge (`KnowledgeBaseLayer`)
- Related records with search capability
- `KnowledgeLink(sourceRecordId, targetRecordId, linkType, description)`
- `linkType`: `DERIVED_FROM`, `COUNTERARGUES`, `SUPPORTS`, `REFERENCES`, `EVOLVED_FROM`
- Simple full-text search: `query -> [recordIds with score]`

#### Layer 6: Skills & Procedures (`SkillsLayer`)
- Verified procedures, workflows, macro-recipes
- `SkillRecord(name, description, version, categories, prerequisites, steps, successCriteria, failureModes, relatedRecordIds, contributor, date, confidence)`
- `categories`: `PLANNING`, `EXECUTION`, `DEBUGGING`, `TESTING`, `DEPLOYMENT`, `UI`
- Steps are checked-off sequences with `stepName, status(pending/inProgress/completed/failed), note`
- Linked to other records via `relatedRecordIds`

### 3. Context Compiler
Minimal context compiler that:
- Accepts: `taskType, maxTokens, priority, expiryFilter, accessFilter`
- Selects records by: relevance score (keyword match in title/content, layer priority, confidence weighting), budget constraint, freshness filter, access control
- Outputs: `CompiledContext(records, totalTokens, exclusionReason, selectionLogic)`
- Explains selection: for each included record: `why included: [layer, keyword match, confidence, relevance score]`
- Excluded records get: `why excluded: [budget, stale, low confidence, access denied]`
- Budget-aware: if total tokens > maxTokens, drop lowest-relevance records, recompute

### 4. Data Model Details

Each `ContextRecord` has:
- `id`: UUID (generated server-side / SQLite rowid)
- `type`: one of `IDENTITY, KNOWLEDGE, TASK, EVENT, LINK, SKILL`
- `version`: Long (for optimistic locking / schema evolution)
- `createdAt, updatedAt`: Long (epoch ms)
- `expiresAt`: Long? (for time-bounded records)
- `confidence`: Float (0.0-1.0), default 1.0
- `isActive`: Boolean
- `source`: `SYSTEM, USER, AGENT, EXTERNAL`
- `accessLevel`: `PRIVATE, TEAM, ORGANIZATION`
- `links`: List<ContextLink> (targetRecordId, linkType, description)

ContextLink:
- `targetRecordId`: UUID
- `linkType`: `DERIVED_FROM, COUNTERARGUES, SUPPORTS, REFERENCES, EVOLVED_FROM`
- `description`: optional free text

ContextRecord subtypes:
- `IdentityRecord`: `rules: String`, `version: String`
- `KnowledgeRecord`: `content: String`, `tags: List<String>`, `relatedLinks: List<ContextLink>`
- `TaskRecord`: `state: TaskState, stage: TaskStage, blockers: List<String>, nextActions: List<String>, contextRecordIds: List<UUID>`
- `EventRecord`: `eventType: EventType, outcome: String?`, `relatedRecordIds: List<UUID>`
- `SkillRecord`: `categories: List<SkillCategory>, steps: List<SkillStep>, successCriteria: String, failureModes: String`

### 4. Integration Points

| Integration | Component | What it reads/writes |
|-------------|-----------|----------------------|
| `DataStorageManager` | Storage layer | Schema versioning, migration, backup/restore, export/import |
| `SqliteScriptStore` pattern | Script layer | CRUD + dedup pattern for SQLite store |
| `AndroidSecretStore` | Security | No secrets stored in Context Engine |
| `SecurePreferences` | Security | Optional encryption if needed for sensitive facts |
| `SecurityGuard` | Security | Access control checks before write |
| `PromptInjectionGuard` | Security | Sanitization of external input before storage |
| `AuthorizationChecker` | Security | Permission checks before CRUD operations |
| `AiProviderRegistry, AiProvider` | AI Runtime | Reads compiled context for task planning |
| `AiToolRegistry` | AI Runtime | Context influences tool selection |
| `ScriptEngine` | Automation | Context may influence script execution |
| `AutomationEngine` | Automation | Context state tracking |

### 5. Risks and Mitigations

| Risk | Mitigation |
|------|------------|
| Context growth beyond bounds | Token budget in ContextCompiler; automatic pruning; TTL via expiresAt |
| Fact vs hypothesis confusion | Explicit `recordType` field (FACT vs HYPOTHESIS vs DECISION); confidence scores; source tracking |
| Data corruption / schema mismatch | Schema version (like StorageSchemaManager); migration scripts; integrity checks (like StorageTest) |
| Stale data / expiry | `expiresAt` field; ContextCompiler filters by freshness; automatic cleanup |
| Unauthorized access | SecurityGuard checks; PromptInjectionGuard sanitization; Android permission checks |
| Circular links / dedup issues | Link validation on write; UUID uniqueness; dedup by natural key on read |
| Token budget miscalculation | Precise token estimation per record type; ContextCompiler budget enforcement; test coverage |
| Interference with existing data | Namespace isolation (`com.minis.aiautomationhub.context`); schema versioning; migration path from v0; parallel with existing storage |

### 6. Migration Path from v0
- **v0 (initial)**: Basic ContextRecord table with minimal fields, no links, no layers
- **v1**: Add `type, version, expiresAt, confidence, isActive, source, accessLevel, links` fields
- **v2**: Add `layer` field for explicit layer assignment; add search index
- **v3**: Add `subtype` per record type; add fulltext search support

Migration script follows pattern from `DataStorageManager`/`StorageSchemaManager`.

### 7. API Summary

```kotlin
// ContextStore interface (follows SqliteScriptStore pattern)
interface ContextStore {
    suspend save(record: ContextRecord): Result<ContextRecord, ContextError>
    suspend update(record: ContextRecord): Result<ContextRecord, ContextError>
    suspend delete(id: UUID): Result<Unit, ContextError>
    suspend get(id: UUID): Result<ContextRecord?, ContextError>
    suspend search(query: String, filter: ContextQuery?): Result<PagedResult<ContextRecord>, ContextError>
    suspend getByNaturalKey(key: String): Result<ContextRecord?, ContextError>
    suspend beginTransaction(): ContextTransaction
    suspend commitTransaction(): Result<Unit, ContextError>
    suspend rollbackTransaction(): Result<Unit, ContextError>
}

// ContextQuery for filtering
data class ContextQuery(
    types: List<ContextRecordType>? = null,
    layers: List<ContextLayer>? = null,
    confidenceMin: Float? = null,
    confidenceMax: Float? = null,
    tags: List<String>? = null,
    dateFrom: Long? = null,
    dateTo: Long? = null,
    isActive: Boolean? = null,
    linkTarget: UUID? = null,
    linkType: ContextLink.LinkType? = null
)

// ContextCompiler
data class CompiledContext(
    records: List<ContextRecord>,
    totalTokens: Int,
    exclusionReason: String?,  // null = all included
    selectionLogic: List<SelectionLogicItem>
)

data class SelectionLogicItem(
    recordId: UUID,
    whyIncluded: List<SelectionReason>,
    whyExcluded: List<SelectionReason>
)

enum class SelectionReason(
    KEYWORD_MATCH, CONFIDENCE_THRESHOLD, LAYER_PRIORITY, FRESHNESS, ACCESS_CONTROL, BUDGET_EXCEEDED
)

// ContextRecordType
enum class ContextRecordType(IDENTITY, KNOWLEDGE, TASK, EVENT, LINK, SKILL)

// ContextLayer
enum class ContextLayer(IDENTITY, KNOWLEDGE, TASK, EVENT, LINK, SKILL)

// ContextRecordSubtype (per type)
data class IdentitySubtype(rules: String, version: String?)
knowledgeSubtype(content: String, tags: List<String>?, relatedLinks: List<ContextLink>?)
taskSubtype(state: TaskState, stage: TaskStage, blockers: List<String>, nextActions: List<String>?, contextRecordIds: List<UUID>?)
eventSubtype(eventType: EventType, outcome: String?, relatedRecordIds: List<UUID>?)
skillSubtype(categories: List<SkillCategory>, steps: List<SkillStep>, successCriteria: String, failureModes: String)

// Result types
sealed class ContextError(val code: ContextError.Code, val message: String)
object ContextError.NotFound : ContextError(404, "Context record not found")
object ContextError.DuplicateKey : ContextError(409, "Context record with natural key already exists")
object ContextError.StaleRecord : ContextError(409, "Record version mismatch - concurrent modification")
object ContextError.ValidationFailed : ContextError(400, "Record validation failed")
object ContextError.BudgetExceeded : ContextError(400, "Compiled context exceeds token budget")
object ContextError.AccessDenied : ContextError(403, "Access denied by security policy")
object ContextError.NotInitialized : ContextError(500, "Context store not initialized")

// Context Compiler result
data class TokenEstimate(tokenCount: Int, breakdown: Map<ContextRecordType, Int>)
```

### 7. Test Plan (Stage E)

| Test Category | Description | Expected |
|---------------|-------------|----------|
| **Dedup** | Insert duplicate natural key; expect update, not duplicate | No duplicate records |
| **Priority** | Records with higher confidence selected first under budget | Higher confidence ranked above lower |
| **Budget** | totalTokens > maxTokens triggers dropping lowest relevance | Exactly maxTokens records included |
| **Staleness** | Records with expiresAt < now filtered out | Stale records excluded |
| **Access** | Records with accessLevel != PRIVATE filtered for non-principal | Only PRIVATE records visible to unauthorized |
| **Crash recovery** | Transaction not committed; next start resumes correctly | No data loss, resumes from last commit |
| **Migration** | Schema v0 -> v1 upgrade preserves all records | All records survive migration |
| **Search** | Query "launcher" returns relevant records | Relevant records ranked highest |
| **Idempotency** | Same save() called twice produces same state | State unchanged after second call |

### 8. Open Questions / Future Extensions
- Should Context Engine be app-private or shared via ContentProvider?
- Should Context Compiler use embedding similarity (ML-based) or keyword matching?
- Should there be a web UI for managing context (admin panel)?
- Should Context Engine integrate with AutomationEngine task tracking?
- Should there be a REST API for remote access (optional, behind auth)?

---

## Next Stage: Stage B — Minimal Vertical Slice

Implement the following MVP:
1. ContextRecord data model + SQLite schema (v0 + v1 migration)
2. ContextStore interface + SqliteContextStore implementation
3. Basic CRUD operations (save, get, delete, search)
4. ContextCompiler with budget filtering and selection logic
5. Basic tests for dedup, budget, staleness, search

Then proceed to Stages C-E incrementally.

**Implementation will NOT:**
- Add Android UI components
- Add network dependencies
- Add cloud sync
- Add admin UI
- Modify existing data structures without migration

**Implementation WILL:**
- Follow existing SQLite pattern (SqliteScriptStore)
- Use existing namespace conventions
- Follow existing security patterns (no secrets, PromptInjectionGuard sanitization)
- Test with local JVM tests only (no device required)
- Keep changes minimal and isolated

--- 

**Stage A Complete**: Architecture documented, data model designed, integration points identified, risks assessed, API defined, test plan outlined.

---
