package com.past9.phoneaos.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * A screen-based reply is intentionally stricter than a notification rule: it requires exact,
 * app-owned accessibility resource IDs for an incoming message view, input field and send button.
 * No empty keyword/catch-all is allowed. Rules are disabled until the user opts in.
 */
data class AccessibilityReplyRule(
    val id: String,
    val packageName: String,
    val incomingMessageViewId: String,
    val inputViewId: String,
    val sendButtonViewId: String,
    val keyword: String,
    val reply: String,
    val enabled: Boolean = false,
)

data class AccessibilityReplyNode(
    val resourceId: String,
    val path: List<Int>,
    val text: String,
    val enabled: Boolean,
    val editable: Boolean,
    val clickable: Boolean,
    val password: Boolean,
    val bounds: String = "",
)

data class AccessibilityReplyPlan(
    val ruleId: String,
    val packageName: String,
    val generation: Long,
    val incomingText: String,
    val reply: String,
    val inputPath: List<Int>,
    val sendPath: List<Int>,
)

object AccessibilityReplyRules {
    fun decode(raw: String?): List<AccessibilityReplyRule> = runCatching {
        val array = JSONArray(raw ?: "[]")
        (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            val rule = AccessibilityReplyRule(
                id = o.optString("id").trim().take(80),
                packageName = o.optString("packageName").trim().take(255),
                incomingMessageViewId = o.optString("incomingMessageViewId").trim().take(255),
                inputViewId = o.optString("inputViewId").trim().take(255),
                sendButtonViewId = o.optString("sendButtonViewId").trim().take(255),
                keyword = o.optString("keyword").trim().take(MAX_KEYWORD),
                reply = o.optString("reply").trim().take(MAX_REPLY),
                enabled = o.optBoolean("enabled", false),
            )
            rule.takeIf(::isWellFormed)
        }.take(MAX_RULES)
    }.getOrDefault(emptyList())

    fun encode(rules: List<AccessibilityReplyRule>): String = JSONArray().apply {
        rules.take(MAX_RULES).filter(::isWellFormed).forEach { r ->
            put(JSONObject()
                .put("id", r.id).put("packageName", r.packageName)
                .put("incomingMessageViewId", r.incomingMessageViewId)
                .put("inputViewId", r.inputViewId).put("sendButtonViewId", r.sendButtonViewId)
                .put("keyword", r.keyword).put("reply", r.reply).put("enabled", r.enabled))
        }
    }.toString()

    fun isWellFormed(r: AccessibilityReplyRule): Boolean =
        r.id.isNotBlank() && AutoReplyRules.isSupportedPackage(r.packageName) &&
            r.incomingMessageViewId.isNotBlank() && r.inputViewId.isNotBlank() && r.sendButtonViewId.isNotBlank() &&
            setOf(r.incomingMessageViewId, r.inputViewId, r.sendButtonViewId).size == 3 &&
            r.keyword.isNotBlank() && r.reply.isNotBlank() && r.reply.length <= MAX_REPLY

    /** Resolve only an unambiguous incoming-message/input/send triple from the exact foreground app. */
    fun plan(
        rules: List<AccessibilityReplyRule>,
        packageName: String,
        generation: Long,
        nodes: List<AccessibilityReplyNode>,
        incomingPath: List<Int>? = null,
    ): AccessibilityReplyPlan? {
        if (packageName.isBlank()) return null
        val candidates = rules.filter { it.enabled && isWellFormed(it) && it.packageName == packageName }
        for (rule in candidates) {
            val incoming = nodes.filter { it.resourceId == rule.incomingMessageViewId && it.text.isNotBlank() && !it.password }
                .filter { incomingPath == null || it.path == incomingPath }
                .filter { it.text.contains(rule.keyword, ignoreCase = true) }
            val inputs = nodes.filter { it.resourceId == rule.inputViewId && it.enabled && it.editable && !it.password }
            val sends = nodes.filter { it.resourceId == rule.sendButtonViewId && it.enabled && it.clickable && !it.password }
            // More than one possible message/input/send is ambiguous; fail closed rather than guess.
            if (incoming.size != 1 || inputs.size != 1 || sends.size != 1) continue
            val message = incoming.single().text
            if (AutoReplyRules.isSensitiveMessage("", message)) continue
            return AccessibilityReplyPlan(rule.id, packageName, generation, message.take(MAX_INCOMING_TEXT), rule.reply,
                inputs.single().path.toList(), sends.single().path.toList())
        }
        return null
    }

    /** Re-check the exact recipient app, fresh screen generation, and unique post-type controls before send. */
    fun maySubmit(
        rule: AccessibilityReplyRule,
        plan: AccessibilityReplyPlan,
        packageName: String,
        generation: Long,
        nodes: List<AccessibilityReplyNode>,
    ): Boolean {
        if (!rule.enabled || !isWellFormed(rule) || plan.ruleId != rule.id || plan.packageName != rule.packageName ||
            packageName != rule.packageName || generation != plan.generation || plan.reply != rule.reply) return false
        val inputs = nodes.filter { it.resourceId == rule.inputViewId && it.enabled && it.editable && !it.password && it.text == rule.reply }
        val sends = nodes.filter { it.resourceId == rule.sendButtonViewId && it.enabled && it.clickable && !it.password }
        return inputs.size == 1 && inputs.single().path == plan.inputPath && sends.size == 1 && sends.single().path == plan.sendPath
    }

    const val MAX_RULES = 50
    const val MAX_KEYWORD = 160
    const val MAX_REPLY = 500
    const val MAX_INCOMING_TEXT = 500
}
