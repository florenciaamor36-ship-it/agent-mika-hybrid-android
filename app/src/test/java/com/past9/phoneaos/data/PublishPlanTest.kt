package com.past9.phoneaos.data

import org.junit.Assert.*
import org.junit.Test

class PublishPlanTest {
    private fun plan(approved: Boolean = false, at: Long = 10_000L) = PublishPlan(
        id = "p1", packageName = "app.social", caption = "Post text", scheduledAt = at,
        approvedForScheduledPublish = approved, createdAt = 1L,
    )

    @Test fun scheduleRequiresExactTargetCaptionAndFutureTime() {
        assertNull(plan().copy(packageName = "").schedule(1))
        assertNull(plan().copy(caption = " ").schedule(1))
        assertNull(plan(at = 1).schedule(1))
        assertEquals(PublishPlan.Status.SCHEDULED, plan().schedule(1)?.status)
    }

    @Test fun duePostNeedsExplicitConsentAndExactForegroundApp() {
        val noConsent = plan().schedule(1)!!.beginDuePublish(10_000, "app.social")!!
        assertEquals(PublishPlan.Status.NEEDS_REVIEW, noConsent.status)
        val wrongApp = plan(approved = true).schedule(1)!!.beginDuePublish(10_000, "app.other")!!
        assertEquals(PublishPlan.Status.NEEDS_REVIEW, wrongApp.status)
        assertEquals("Target app is not in the foreground", wrongApp.lastError)
        val ready = plan(approved = true).schedule(1)!!.beginDuePublish(10_000, "app.social")!!
        assertEquals(PublishPlan.Status.PUBLISHING, ready.status)
    }

    @Test fun uncertainPublishIsNotRetriedAndTerminalItemsCannotBeCancelled() {
        val sending = plan(approved = true).schedule(1)!!.beginDuePublish(10_000, "app.social")!!
        val failed = sending.finish(false, 11_000, "Outcome uncertain")!!
        assertEquals(PublishPlan.Status.FAILED, failed.status)
        assertNull(failed.beginDuePublish(20_000, "app.social"))
        val posted = sending.finish(true, 11_000)!!
        assertEquals(PublishPlan.Status.PUBLISHED, posted.status)
        assertNull(posted.cancel(12_000))
    }
}
