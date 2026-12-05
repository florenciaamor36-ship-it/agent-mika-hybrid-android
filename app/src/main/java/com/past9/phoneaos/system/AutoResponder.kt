package com.past9.phoneaos.system

import android.app.Notification
import android.app.RemoteInput
import android.content.Intent
import android.os.Bundle
import android.service.notification.StatusBarNotification
import com.past9.phoneaos.data.AgentSettings
import com.past9.phoneaos.data.AutoReplyRules
import java.util.concurrent.ConcurrentHashMap

/**
 * Sends only a saved, user-written reply through a notification's own RemoteInput action.
 * There is no screen scraping, generated text, retry, or action on an app without a reply control.
 */
internal object AutoResponder {
    private const val DUPLICATE_WINDOW_MS = 10 * 60_000L
    private const val GLOBAL_WINDOW_MS = 10 * 60_000L
    private const val GLOBAL_LIMIT = 5
    private val recentByNotification = ConcurrentHashMap<String, Long>()
    private val recentSends = ArrayDeque<Long>()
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
        val now = System.currentTimeMillis()
        synchronized(lock) {
            recentByNotification.entries.removeIf { now - it.value > DUPLICATE_WINDOW_MS }
            while (recentSends.isNotEmpty() && now - recentSends.first() > GLOBAL_WINDOW_MS) recentSends.removeFirst()
            if (recentByNotification.containsKey(key) || recentSends.size >= GLOBAL_LIMIT) return false
            // Reserve before sending: if Android reports an ambiguous failure, do not risk a duplicate reply.
            recentByNotification[key] = now
            recentSends.addLast(now)
        }

        val fillIn = Intent()
        val results = Bundle().apply { remoteInputs.forEach { putCharSequence(it.resultKey, rule.reply) } }
        RemoteInput.addResultsToIntent(remoteInputs, fillIn, results)
        return runCatching {
            action.actionIntent.send(reader, 0, fillIn)
            true
        }.getOrDefault(false)
    }
}
