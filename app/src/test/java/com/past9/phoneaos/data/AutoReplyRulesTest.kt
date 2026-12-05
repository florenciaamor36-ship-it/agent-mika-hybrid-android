package com.past9.phoneaos.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AutoReplyRulesTest {
    @Test fun onlyEnabledExactPackageRulesMatch() {
        val rules = listOf(
            AutoReplyRule("off", "com.whatsapp", "hello", "away", enabled = false),
            AutoReplyRule("other-app", "com.whatsapp.w4b", "hello", "mail reply", enabled = true),
            AutoReplyRule("right", "com.whatsapp", "hello", "I'll reply later", enabled = true),
        )
        assertEquals("right", AutoReplyRules.match(rules, "com.whatsapp", "Sam", "Hello there")?.id)
        assertNull(AutoReplyRules.match(rules, "com.whatsapp.beta", "Sam", "Hello there"))
        assertNull(AutoReplyRules.match(rules, "com.whatsapp", "Sam", "Goodbye"))
    }

    @Test fun securityAndFinancialPromptsNeverMatchEvenCatchAllRules() {
        val rule = AutoReplyRule("all", "com.whatsapp", "", "Away", enabled = true)
        assertNull(AutoReplyRules.match(listOf(rule), "com.whatsapp", "Your login code", "123456"))
        assertNull(AutoReplyRules.match(listOf(rule), "com.whatsapp", "Payment confirmation", "Transfer received"))
        assertNull(AutoReplyRules.match(listOf(rule), "com.whatsapp", "", "Tu código de verificación es 123456"))
        assertNull(AutoReplyRules.match(listOf(rule), "com.whatsapp", "", "Confirmación de pago pendiente"))
        assertEquals("all", AutoReplyRules.match(listOf(rule), "com.whatsapp", "Sam", "Can you call me?")?.id)
    }

    @Test fun blankKeywordIsExplicitCatchAllForTheSelectedApp() {
        val rule = AutoReplyRule("all", "com.whatsapp", "", "Away", enabled = true)
        assertEquals(rule.id, AutoReplyRules.match(listOf(rule), "com.whatsapp", "Sam", "Anything")?.id)
    }

    @Test fun persistenceDropsInvalidRulesAndBoundsUserText() {
        val raw = """[{"id":"ok","packageName":"com.whatsapp","keyword":"hello","reply":"fine","enabled":true},{"id":"bad","packageName":"","reply":"no"}]"""
        val decoded = AutoReplyRules.decode(raw)
        assertEquals(1, decoded.size)
        assertEquals("com.whatsapp", decoded.single().packageName)
        assertEquals(decoded, AutoReplyRules.decode(AutoReplyRules.encode(decoded)))
    }

    @Test fun onlyWhatsAppAndWhatsAppBusinessCanAutoReply() {
        val w = AutoReplyRule("w", "com.whatsapp", "", "Away", enabled = true)
        val b = AutoReplyRule("b", "com.whatsapp.w4b", "", "Away business", enabled = true)
        val unsupported = AutoReplyRule("x", "org.telegram.messenger", "", "No", enabled = true)
        assertEquals("w", AutoReplyRules.match(listOf(w), "com.whatsapp", "Sam", "Hi")?.id)
        assertEquals("b", AutoReplyRules.match(listOf(b), "com.whatsapp.w4b", "Sam", "Hi")?.id)
        assertNull(AutoReplyRules.match(listOf(unsupported), "org.telegram.messenger", "Sam", "Hi"))
        assertEquals(listOf(w, b), AutoReplyRules.decode(AutoReplyRules.encode(listOf(w, b, unsupported))))
    }

}
