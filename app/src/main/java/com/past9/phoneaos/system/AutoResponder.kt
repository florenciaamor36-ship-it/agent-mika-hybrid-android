package com.past9.phoneaos.system

import android.app.Notification
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.notification.StatusBarNotification
import com.past9.phoneaos.data.AgentSettings
import com.past9.phoneaos.data.AutoReplyRules
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

/**
 * Sends only a saved, user-written reply through a notification's own RemoteInput action.
 * There is no screen scraping, generated text, retry, or action on an app without a reply control.
 */
internal object AutoResponder {
    private const val DUPLICATE_WINDOW_MS = 10 * 60_000L
    private const val GLOBAL_WINDOW_MS = 10 * 60_000L
    private const val GLOBAL_LIMIT = 5
    private const val PREFS = "auto_reply_guard"
    private const val SENT = "sent_times"
    private const val KEYS = "sent_notification_keys"
    private val lock = Any()

    fun replyIfMatched(reader: NotificationReader, sbn: StatusBarNotification, settings: AgentSettings): Boolean {
        if (!settings.autoReplyEnabled || sbn.packageName == reader.packageName || sbn.packageName !in settings.notifApps) return false
        val notification = sbn.notification ?: return false
        if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return false
        val title = notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (notification.extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: notification.extras.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
        val rule = AutoReplyRules.match(settings.autoReplyRules, sbn.packageName, title, text) ?: return false

        val packageLabel = runCatching {
            reader.packageManager.getApplicationLabel(reader.packageManager.getApplicationInfo(sbn.packageName, 0)).toString()
        }.getOrDefault(sbn.packageName)
        val blocklist = com.past9.phoneaos.screen.Screens.config(reader).blocklist
        if (blocklist.blocked(sbn.packageName, packageLabel) != null) return false

        // Only a direct, non-activity RemoteInput reply action qualifies. Never open the app or tap the screen here.
        val action = notification.actions.orEmpty().firstOrNull { candidate ->
            candidate.actionIntent?.isActivity != true && !candidate.remoteInputs.isNullOrEmpty()
        } ?: return false
        val remoteInputs = action.remoteInputs?.takeIf { it.isNotEmpty() } ?: return false
        val key = "${sbn.packageName}|${sbn.key}|${rule.id}|${title.hashCode()}|${text.hashCode()}"
        // Persist the reservation before dispatch. An ambiguous send or process restart must not trigger a duplicate.
        if (!reserve(reader, key, System.currentTimeMillis())) return false

        val fillIn = Intent()
        val results = Bundle().apply { remoteInputs.forEach { putCharSequence(it.resultKey, rule.reply) } }
        RemoteInput.addResultsToIntent(remoteInputs, fillIn, results)
        return runCatching {
            action.actionIntent.send(reader, 0, fillIn)
            true
        }.getOrDefault(false)
    }

    private fun reserve(context: Context, notificationKey: String, now: Long): Boolean = synchronized(lock) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val sent = readTimes(prefs.getString(SENT, null)).filter { now - it in 0..GLOBAL_WINDOW_MS }
        val keys = readKeys(prefs.getString(KEYS, null)).filterValues { now - it in 0..DUPLICATE_WINDOW_MS }
        val stableKey = sha256(notificationKey)
        if (stableKey in keys || sent.size >= GLOBAL_LIMIT) return@synchronized false
        val nextKeys = JSONObject().apply { keys.forEach { (key, time) -> put(key, time) }; put(stableKey, now) }
        val nextSent = JSONArray().apply { (sent + now).forEach(::put) }
        // If Android cannot persist the guard, fail closed: do not send an unprotected automatic reply.
        prefs.edit().putString(KEYS, nextKeys.toString()).putString(SENT, nextSent.toString()).commit()
    }

    private fun readTimes(raw: String?): List<Long> = runCatching {
        val array = JSONArray(raw ?: "[]")
        (0 until array.length()).mapNotNull { array.optLong(it, -1L).takeIf { value -> value >= 0 } }
    }.getOrDefault(emptyList())

    private fun readKeys(raw: String?): Map<String, Long> = runCatching {
        val obj = JSONObject(raw ?: "{}")
        obj.keys().asSequence().mapNotNull { key -> obj.optLong(key, -1L).takeIf { it >= 0 }?.let { key to it } }.toMap()
    }.getOrDefault(emptyMap())

    private fun sha256(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
}
