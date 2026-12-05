package com.past9.phoneaos.data

import org.junit.Assert.*
import org.junit.Test

class AccessibilityReplyRulesTest {
    private fun rule(enabled: Boolean = true) = AccessibilityReplyRule(
        id = "rule", packageName = "com.whatsapp", incomingMessageViewId = "com.whatsapp:id/incoming",
        inputViewId = "com.whatsapp:id/composer", sendButtonViewId = "com.whatsapp:id/send",
        keyword = "hola", reply = "Ahora te respondo", enabled = enabled,
    )
    private fun nodes(message: String = "Hola, estás?", inputEnabled: Boolean = true) = listOf(
        AccessibilityReplyNode("com.whatsapp:id/incoming", listOf(0, 1), message, true, false, false, false),
        AccessibilityReplyNode("com.whatsapp:id/composer", listOf(0, 2), "", inputEnabled, true, false, false),
        AccessibilityReplyNode("com.whatsapp:id/send", listOf(0, 3), "Enviar", true, false, true, false),
    )

    @Test fun requiresExactEnabledAppAndMatchingIncomingMessage() {
        assertNotNull(AccessibilityReplyRules.plan(listOf(rule()), "com.whatsapp", 7, nodes()))
        assertNull(AccessibilityReplyRules.plan(listOf(rule()), "com.whatsapp.beta", 7, nodes()))
        assertNull(AccessibilityReplyRules.plan(listOf(rule(false)), "com.whatsapp", 7, nodes()))
        assertNull(AccessibilityReplyRules.plan(listOf(rule()), "com.whatsapp", 7, nodes("Nos vemos mañana")))
    }

    @Test fun refusesAmbiguousOrUnsafeControlsAndSensitiveText() {
        assertNull(AccessibilityReplyRules.plan(listOf(rule()), "com.whatsapp", 7, nodes("Tu código de verificación es 443221")))
        assertNull(AccessibilityReplyRules.plan(listOf(rule()), "com.whatsapp", 7, nodes().plus(nodes().first())))
        val repeatedRows = nodes().plus(nodes().first().copy(path = listOf(0, 4), text = "Hola otra vez"))
        assertEquals(listOf(0, 2), AccessibilityReplyRules.plan(listOf(rule()), "com.whatsapp", 7, repeatedRows, listOf(0, 1))?.inputPath)
        assertEquals("Hola otra vez", AccessibilityReplyRules.plan(listOf(rule()), "com.whatsapp", 7, repeatedRows, listOf(0, 4))?.incomingText)
        assertNull(AccessibilityReplyRules.plan(listOf(rule()), "com.whatsapp", 7, nodes(inputEnabled = false)))
        val passwordInput = nodes().map { if (it.resourceId.endsWith("composer")) it.copy(password = true) else it }
        assertNull(AccessibilityReplyRules.plan(listOf(rule()), "com.whatsapp", 7, passwordInput))
    }

    @Test fun selectorIdsMustBeExplicitDistinctAndPersistDisabledByDefault() {
        assertFalse(AccessibilityReplyRules.isWellFormed(rule().copy(keyword = " ")))
        assertFalse(AccessibilityReplyRules.isWellFormed(rule().copy(sendButtonViewId = "com.whatsapp:id/composer")))
        val disabled = rule(enabled = false)
        assertEquals(listOf(disabled), AccessibilityReplyRules.decode(AccessibilityReplyRules.encode(listOf(disabled))))
        assertTrue(AccessibilityReplyRules.decode(AccessibilityReplyRules.encode(listOf(disabled))).single().enabled.not())
    }

    @Test fun planCarriesOnlyChosenPathsAndFreshGeneration() {
        val plan = AccessibilityReplyRules.plan(listOf(rule()), "com.whatsapp", 42, nodes())!!
        assertEquals(42L, plan.generation)
        assertEquals(listOf(0, 2), plan.inputPath)
        assertEquals(listOf(0, 3), plan.sendPath)
        assertEquals("Ahora te respondo", plan.reply)
    }

    @Test fun sendRequiresExactTypedTextFreshAppAndUniqueSendButton() {
        val r = rule()
        val typed = nodes().map { if (it.resourceId.endsWith("composer")) it.copy(text = r.reply) else it }
        val plan = AccessibilityReplyRules.plan(listOf(r), "com.whatsapp", 8, typed)!!
        assertTrue(AccessibilityReplyRules.maySubmit(r, plan, "com.whatsapp", 8, typed))
        assertFalse(AccessibilityReplyRules.maySubmit(r, plan, "other.app", 8, typed))
        assertFalse(AccessibilityReplyRules.maySubmit(r, plan, "com.whatsapp", 9, typed))
        assertFalse(AccessibilityReplyRules.maySubmit(r, plan, "com.whatsapp", 8, nodes()))
        assertFalse(AccessibilityReplyRules.maySubmit(r, plan, "com.whatsapp", 8, typed.plus(typed.last())))
        assertFalse(AccessibilityReplyRules.maySubmit(r.copy(enabled = false), plan, "com.whatsapp", 8, typed))
    }

    @Test fun onlyWhatsAppAndWhatsAppBusinessPackagesAreSupported() {
        assertTrue(AccessibilityReplyRules.isWellFormed(rule()))
        assertTrue(AccessibilityReplyRules.isWellFormed(rule().copy(packageName = "com.whatsapp.w4b")))
        assertFalse(AccessibilityReplyRules.isWellFormed(rule().copy(packageName = "com.telegram.messenger")))
        assertNull(AccessibilityReplyRules.plan(listOf(rule().copy(packageName = "com.telegram.messenger")), "com.telegram.messenger", 7, nodes()))
    }

}
