package com.minis.aiautomationhub.context

/**
 * Six layers of the Persistent Context Engine.
 * Each record belongs to exactly one layer.
 */
enum class ContextLayer {
    /**
     * Layer 1: Identity & Rules
     * Stable instructions, constraints, system rules.
     */
    IDENTITY,

    /**
     * Layer 2: Semantic Project Knowledge
     * Structured knowledge about project, architecture, decisions.
     */
    KNOWLEDGE,

    /**
     * Layer 3: Operational Task State
     * Current tasks, stages, blockers, next actions.
     */
    TASK,

    /**
     * Layer 4: Episodic Event Log
     * Chronology of events, results, changes.
     */
    EVENT,

    /**
     * Layer 5: Linked/Searchable Knowledge
     * Related records with search capability.
     */
    LINK,

    /**
     * Layer 6: Skills & Procedures
     * Verified procedures, workflows, macro-recipes.
     */
    SKILL
}
