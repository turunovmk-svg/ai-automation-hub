package com.minis.aiautomationhub.script

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import java.security.MessageDigest

/**
 * Stable digest of executable workflow state for safe checkpoint/resume.
 *
 * Presentation-only edits (name, status, node layout) do not invalidate progress.
 * Steps, graph edges, workflow identity and version do. Object keys are sorted
 * recursively while array order is retained because step/branch order is semantic.
 */
internal fun executionFingerprint(script: ScriptDefinition): String {
    val executable = ModelGson.gson.toJsonTree(script).asJsonObject
    executable.remove("name")
    executable.remove("status")
    executable.remove("layout")
    val canonicalJson = canonicalizeJson(executable).toString()
    val digest = MessageDigest.getInstance("SHA-256")
        .digest(canonicalJson.toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { byte -> "%02x".format(byte) }
}

private fun canonicalizeJson(element: JsonElement): JsonElement = when {
    element.isJsonObject -> JsonObject().also { sorted ->
        element.asJsonObject.entrySet().sortedBy { it.key }.forEach { (key, value) ->
            sorted.add(key, canonicalizeJson(value))
        }
    }
    element.isJsonArray -> JsonArray().also { ordered ->
        element.asJsonArray.forEach { ordered.add(canonicalizeJson(it)) }
    }
    else -> element.deepCopy()
}
