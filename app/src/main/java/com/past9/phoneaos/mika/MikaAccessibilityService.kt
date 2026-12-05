package com.past9.phoneaos.mika

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.graphics.Rect
import android.graphics.Path
import android.os.Bundle
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.past9.phoneaos.App
import com.past9.phoneaos.data.AccessibilityReplyNode
import com.past9.phoneaos.data.AccessibilityReplyRules
import com.past9.phoneaos.mika.MikaScreenPolicy
import com.past9.phoneaos.screen.Screens

/** A small, opt-in accessibility bridge inspired by Mika. It stores no event text or screenshots. */
class MikaAccessibilityService : AccessibilityService() {
    data class Node(
        val id: Int,
        val path: List<Int>,
        val role: String,
        val text: String,
        val hint: String,
        val resourceId: String,
        val bounds: Rect,
        val clickable: Boolean,
        val editable: Boolean,
        val password: Boolean,
        val scrollable: Boolean,
        val enabled: Boolean,
    )
    data class Snapshot(val packageName: String, val generation: Long, val nodes: List<Node>)

    private val autoReplyParentJob = SupervisorJob()
    private val autoReplyScope = CoroutineScope(autoReplyParentJob + Dispatchers.Main.immediate)
    private var autoReplyJob: Job? = null
    private var processingAutoReply = false
    /** Hashes only; screen text is never persisted or logged. */
    private val observedScreenMessages = mutableMapOf<String, String>()

    override fun onServiceConnected() { super.onServiceConnected(); instance = this; generation.incrementAndGet() }
    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        // Track only that the screen changed. Never retain event text, notification text or contents.
        val relevant = event.eventType in setOf(
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, AccessibilityEvent.TYPE_WINDOWS_CHANGED,
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED, AccessibilityEvent.TYPE_VIEW_SCROLLED,
            AccessibilityEvent.TYPE_VIEW_CLICKED, AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED,
            AccessibilityEvent.TYPE_VIEW_SELECTED, AccessibilityEvent.TYPE_VIEW_FOCUSED,
            AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED,
        )
        if (!relevant) return
        generation.incrementAndGet()
        if (processingAutoReply || event.eventType !in setOf(
                AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED, AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED,
            )) return
        val sourceSignal = runCatching {
            val source = event.source ?: return@runCatching null
            try {
                val bounds = Rect().also(source::getBoundsInScreen)
                SourceSignal(source.viewIdResourceName.orEmpty(), source.text?.toString().orEmpty().ifBlank { source.contentDescription?.toString().orEmpty() }, bounds)
            } finally { source.recycle() }
        }.getOrNull() ?: return
        if (sourceSignal.resourceId.isBlank() || sourceSignal.text.isBlank()) return
        val eventPackage = event.packageName?.toString().orEmpty()
        if (eventPackage.isBlank() || eventPackage == packageName) return
        autoReplyJob?.cancel()
        autoReplyJob = autoReplyScope.launch {
            delay(350)
            processingAutoReply = true
            try { runCatching { attemptScreenReply(eventPackage, sourceSignal) } } finally { processingAutoReply = false }
        }
    }

    private data class SourceSignal(val resourceId: String, val text: String, val bounds: Rect)

    private suspend fun attemptScreenReply(eventPackage: String, signal: SourceSignal) {
        val graph = runCatching { App.graph(applicationContext) }.getOrNull() ?: return
        val settings = graph.settings.state.value
        if (!settings.accessibilityAutoReplyEnabled || !enabled(applicationContext)) return
        val snap = snapshot() ?: return
        if (snap.packageName != eventPackage || snap.packageName == packageName) return
        val label = runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(snap.packageName, 0)).toString() }
            .getOrDefault(snap.packageName)
        val blocklist = runCatching { Screens.config(this).blocklist }.getOrNull() ?: return
        if (!MikaScreenPolicy.mayAct(blocklist, snap.packageName, label)) return
        val inputs = snap.nodes.map { n -> AccessibilityReplyNode(n.resourceId, n.path, n.text, n.enabled, n.editable, n.clickable, n.password, n.bounds.toShortString()) }
        // Bind this event to its exact visible node, even in a scrolling chat list with repeated resource IDs.
        val changedNodes = snap.nodes.filter { it.resourceId == signal.resourceId && it.text == signal.text && it.bounds == signal.bounds }
        if (changedNodes.size != 1) return
        val incomingPath = changedNodes.single().path
        val eventRules = settings.accessibilityReplyRules.filter { it.incomingMessageViewId == signal.resourceId }
        val plan = AccessibilityReplyRules.plan(eventRules, snap.packageName, snap.generation, inputs, incomingPath) ?: return
        val observationKey = "${plan.packageName}|${plan.ruleId}"
        val messageDigest = sha256(plan.incomingText)
        val previous = observedScreenMessages.put(observationKey, messageDigest)
        // First view of a conversation is a baseline, not evidence of a newly arrived message.
        if (previous == null || previous == messageDigest) return
        if (!reserveScreenReply(plan)) return
        // The user must have explicitly enabled this app-specific rule and the separate master switch.
        // Reserve before typing: an interrupted or uncertain action is never retried automatically.
        if (!type(plan.inputPath, plan.generation, plan.reply)) return
        delay(350)
        val fresh = snapshot() ?: return
        if (fresh.packageName != plan.packageName) return
        val freshNodes = fresh.nodes.map { n -> AccessibilityReplyNode(n.resourceId, n.path, n.text, n.enabled, n.editable, n.clickable, n.password, n.bounds.toShortString()) }
        val currentPlan = AccessibilityReplyRules.plan(eventRules, fresh.packageName, fresh.generation, freshNodes, incomingPath) ?: return
        if (currentPlan.ruleId != plan.ruleId || currentPlan.incomingText != plan.incomingText || currentPlan.reply != plan.reply) return
        val configuredRule = settings.accessibilityReplyRules.firstOrNull { it.id == currentPlan.ruleId } ?: return
        val verifiedNodes = fresh.nodes.map { n -> AccessibilityReplyNode(n.resourceId, n.path, n.text, n.enabled, n.editable, n.clickable, n.password) }
        if (!AccessibilityReplyRules.maySubmit(configuredRule, currentPlan, fresh.packageName, fresh.generation, verifiedNodes)) return
        click(currentPlan.sendPath, currentPlan.generation)
    }

    private fun reserveScreenReply(plan: com.past9.phoneaos.data.AccessibilityReplyPlan): Boolean = synchronized(screenReplyLock) {
        val prefs = getSharedPreferences(SCREEN_REPLY_PREFS, Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val raw = runCatching { org.json.JSONObject(prefs.getString(SCREEN_REPLY_KEYS, "{}") ?: "{}") }.getOrDefault(org.json.JSONObject())
        val recent = LinkedHashMap<String, Long>()
        val iter = raw.keys()
        while (iter.hasNext()) { val k = iter.next(); val t = raw.optLong(k, -1L); if (t >= 0 && now - t in 0..SCREEN_REPLY_WINDOW_MS) recent[k] = t }
        val key = sha256("${plan.packageName}|${plan.ruleId}|${plan.incomingText}")
        if (key in recent || recent.size >= SCREEN_REPLY_MAX_WINDOW) return@synchronized false
        recent[key] = now
        val next = org.json.JSONObject().apply { recent.forEach { (k, v) -> put(k, v) } }
        prefs.edit().putString(SCREEN_REPLY_KEYS, next.toString()).commit()
    }

    private fun sha256(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    override fun onInterrupt() = Unit
    override fun onUnbind(intent: Intent?): Boolean { autoReplyJob?.cancel(); if (instance === this) instance = null; return super.onUnbind(intent) }
    override fun onDestroy() { autoReplyJob?.cancel(); autoReplyParentJob.cancel(); if (instance === this) instance = null; super.onDestroy() }

    suspend fun snapshot(): Snapshot? = withContext(Dispatchers.Main.immediate) {
        val before = generation.get()
        val root = rootInActiveWindow ?: return@withContext null
        val pkg = root.packageName?.toString().orEmpty()
        val seen = ArrayList<Node>()
        try { collect(root, emptyList(), seen, 0) } finally { root.recycle() }
        // Never label a mixed/changed tree as fresh: actions only accept an unchanged generation.
        if (generation.get() != before) null else Snapshot(pkg, before, seen)
    }

    private fun collect(node: AccessibilityNodeInfo, path: List<Int>, out: MutableList<Node>, depth: Int) {
        if (out.size >= 400 || depth > 32) return
        val password = node.isPassword
        val text = if (password) "" else node.text?.toString().orEmpty().take(500)
        val desc = if (password) "" else node.contentDescription?.toString().orEmpty().take(300)
        val label = text.ifBlank { desc }
        if (label.isNotBlank() || node.isClickable || node.isEditable || node.isScrollable) {
            val rect = Rect(); node.getBoundsInScreen(rect)
            out += Node(out.size, path, node.className?.toString().orEmpty().substringAfterLast('.'), label,
                if (password) "" else node.hintText?.toString().orEmpty().take(200), node.viewIdResourceName.orEmpty(), rect,
                node.isClickable, node.isEditable, password, node.isScrollable, node.isEnabled)
        }
        val count = node.childCount
        for (i in 0 until count) {
            val child = node.getChild(i) ?: continue
            try { collect(child, path + i, out, depth + 1) } finally { child.recycle() }
        }
    }

    suspend fun click(path: List<Int>, expectedGeneration: Long): Boolean = withContext(Dispatchers.Main.immediate) { onFreshNode(path, expectedGeneration) { node ->
        if (!node.isEnabled || node.isPassword) false else {
            if (node.isClickable) return@onFreshNode node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            var target = node.parent
            while (target != null) {
                if (target.isClickable) {
                    val ok = target.isEnabled && target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    target.recycle()
                    return@onFreshNode ok
                }
                val parent = target.parent
                target.recycle()
                target = parent
            }
            false
        }
    } }

    suspend fun type(path: List<Int>, expectedGeneration: Long, value: String): Boolean = withContext(Dispatchers.Main.immediate) { onFreshNode(path, expectedGeneration) { node ->
        if (!node.isEnabled || !node.isEditable || node.isPassword) false else {
            val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value) }
            node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        }
    } }

    suspend fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, expectedGeneration: Long): Boolean {
        return withContext(Dispatchers.Main.immediate) {
        if (generation.get() != expectedGeneration || x1 < 0 || y1 < 0 || x2 < 0 || y2 < 0) return@withContext false
        val dm = resources.displayMetrics
        if (x1 >= dm.widthPixels || x2 >= dm.widthPixels || y1 >= dm.heightPixels || y2 >= dm.heightPixels) return@withContext false
        val path = Path().apply { moveTo(x1.toFloat(), y1.toFloat()); lineTo(x2.toFloat(), y2.toFloat()) }
        val gesture = android.accessibilityservice.GestureDescription.Builder()
            .addStroke(android.accessibilityservice.GestureDescription.StrokeDescription(path, 0, 350))
            .build()
        kotlinx.coroutines.suspendCancellableCoroutine { cont ->
            if (generation.get() != expectedGeneration) { cont.resume(false); return@suspendCancellableCoroutine }
            val accepted = dispatchGesture(gesture, object : GestureResultCallback() {
                override fun onCompleted(description: android.accessibilityservice.GestureDescription) { if (cont.isActive) cont.resume(true) }
                override fun onCancelled(description: android.accessibilityservice.GestureDescription) { if (cont.isActive) cont.resume(false) }
            }, null)
            if (!accepted && cont.isActive) cont.resume(false)
        }
        }
    }

    suspend fun pressBack(): Boolean = withContext(Dispatchers.Main.immediate) { performGlobalAction(GLOBAL_ACTION_BACK) }

    private inline fun onFreshNode(path: List<Int>, expectedGeneration: Long, action: (AccessibilityNodeInfo) -> Boolean): Boolean {
        if (generation.get() != expectedGeneration) return false
        var current = rootInActiveWindow ?: return false
        try {
            for (index in path) {
                val child = current.getChild(index) ?: return false
                current.recycle(); current = child
            }
            if (generation.get() != expectedGeneration) return false
            return action(current)
        } finally { current.recycle() }
    }

    companion object {
        private const val SCREEN_REPLY_PREFS = "accessibility_auto_reply_guard"
        private const val SCREEN_REPLY_KEYS = "sent_message_keys"
        private const val SCREEN_REPLY_WINDOW_MS = 10 * 60_000L
        private const val SCREEN_REPLY_MAX_WINDOW = 5
        private val screenReplyLock = Any()
        @Volatile private var instance: MikaAccessibilityService? = null
        private val generation = AtomicLong(0)
        fun current(): MikaAccessibilityService? = instance
        fun component(context: Context) = ComponentName(context, MikaAccessibilityService::class.java)
        fun enabled(context: Context): Boolean {
            val expected = component(context).flattenToString()
            val raw = runCatching { Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) }.getOrNull().orEmpty()
            return raw.split(':').any { it.equals(expected, true) }
        }
        fun openSettings(context: Context) {
            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
