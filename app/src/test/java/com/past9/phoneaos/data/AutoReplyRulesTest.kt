package com.past9.phoneaos.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AutoReplyRulesTest {
    @Test fun onlyEnabledExactPackageRulesMatch() {
        val rules = listOf(
            AutoReplyRule("off", "app.chat", "hello", "away", enabled = false),
            AutoReplyRule("other-app", "app.mail", "hello", "mail reply", enabled = true),
            AutoReplyRule("right", "app.chat", "hello", "I'll reply later", enabled = true),
        )
        assertEquals("right", AutoReplyRules.match(rules, "app.chat", "Sam", "Hello there")?.id)
        assertNull(AutoReplyRules.match(rules, "app.chat.backup", "Sam", "Hello there"))
        assertNull(AutoReplyRules.match(rules, "app.chat", "Sam", "Goodbye"))
    }

    @Test fun securityAndFinancialPromptsNeverMatchEvenCatchAllRules() {
        val rule = AutoReplyRule("all", "app.chat", "", "Away", enabled = true)
        assertNull(AutoReplyRules.match(listOf(rule), "app.chat", "Your login code", "123456"))
        assertNull(AutoReplyRules.match(listOf(rule), "app.chat", "Payment confirmation", "Transfer received"))
        assertNull(AutoReplyRules.match(listOf(rule), "app.chat", "", "Tu código de verificación es 123456"))
        assertNull(AutoReplyRules.match(listOf(rule), "app.chat", "", "Confirmación de pago pendiente"))
        assertEquals("all", AutoReplyRules.match(listOf(rule), "app.chat", "Sam", "Can you call me?")?.id)
    }

    @Test fun blankKeywordIsExplicitCatchAllForTheSelectedApp() {
        val rule = AutoReplyRule("all", "app.chat", "", "Away", enabled = true)
        assertEquals(rule.id, AutoReplyRules.match(listOf(rule), "app.chat", "Sam", "Anything")?.id)
    }

    @Test fun persistenceDropsInvalidRulesAndBoundsUserText() {
        val raw = """[{"id":"ok","packageName":"app.chat","keyword":"hello","reply":"fine","enabled":true},{"id":"bad","packageName":"","reply":"no"}]"""
        val decoded = AutoReplyRules.decode(raw)
        assertEquals(1, decoded.size)
        assertEquals("app.chat", decoded.single().packageName)
        assertEquals(decoded, AutoReplyRules.decode(AutoReplyRules.encode(decoded)))
    }
}
