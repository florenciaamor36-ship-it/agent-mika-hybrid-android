package com.past9.phoneaos.data

/** A post deliberately prepared for one exact installed app; no global/broadcast target is allowed. */
data class PublishPlan(
    val id: String,
    val packageName: String,
    val caption: String,
    val mediaUris: List<String> = emptyList(),
    val scheduledAt: Long,
    /** Must be explicitly checked while creating this post; false means never publish in background. */
    val approvedForScheduledPublish: Boolean = false,
    val status: Status = Status.DRAFT,
    val createdAt: Long,
    val updatedAt: Long = createdAt,
    val lastError: String = "",
) {
    enum class Status { DRAFT, SCHEDULED, NEEDS_REVIEW, PUBLISHING, PUBLISHED, FAILED, CANCELLED }

    fun schedule(now: Long): PublishPlan? {
        if (status != Status.DRAFT || packageName.isBlank() || caption.isBlank() || scheduledAt <= now) return null
        return copy(status = Status.SCHEDULED, updatedAt = now, lastError = "")
    }

    /** A due post can only run after its stored, explicit per-post consent; it is still app-validated before send. */
    fun beginDuePublish(now: Long, foregroundPackage: String): PublishPlan? {
        if (status != Status.SCHEDULED || scheduledAt > now) return null
        if (!approvedForScheduledPublish) return copy(status = Status.NEEDS_REVIEW, updatedAt = now)
        if (foregroundPackage != packageName) return copy(status = Status.NEEDS_REVIEW, updatedAt = now, lastError = "Target app is not in the foreground")
        return copy(status = Status.PUBLISHING, updatedAt = now, lastError = "")
    }

    /** Ambiguous outcomes are terminal for this attempt: never retry a post automatically. */
    fun finish(success: Boolean, now: Long, detail: String = ""): PublishPlan? {
        if (status != Status.PUBLISHING) return null
        return copy(status = if (success) Status.PUBLISHED else Status.FAILED, updatedAt = now, lastError = detail.take(300))
    }

    fun cancel(now: Long): PublishPlan? = when (status) {
        Status.DRAFT, Status.SCHEDULED, Status.NEEDS_REVIEW, Status.FAILED -> copy(status = Status.CANCELLED, updatedAt = now)
        else -> null
    }
}
