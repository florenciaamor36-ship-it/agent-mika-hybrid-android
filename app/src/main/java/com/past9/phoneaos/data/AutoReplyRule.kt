package com.past9.phoneaos.data

import org.json.JSONArray
import org.json.JSONObject

/** A user-authored, exact-app notification reply rule. No rule is active until its switch is enabled. */
data class AutoReplyRule(
    val id: String,
    val packageName: String,
    val keyword: String,
    val reply: String,
    val enabled: Boolean = false,
)

/** Pure rule matching is kept separate from Android notification APIs so it can be unit-tested. */
object AutoReplyRules {
    /** Screen and notification auto-replies are deliberately limited to the two WhatsApp apps. */
    val SUPPORTED_PACKAGES = setOf("com.whatsapp", "com.whatsapp.w4b")
    fun isSupportedPackage(packageName: String): Boolean = packageName in SUPPORTED_PACKAGES

    fun decode(raw: String?): List<AutoReplyRule> = runCatching {
        val array = JSONArray(raw ?: "[]")
        (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("id").trim()
            val pkg = o.optString("packageName").trim()
            val reply = o.optString("reply").trim()
            if (id.isBlank() || !isSupportedPackage(pkg) || reply.isBlank()) return@mapNotNull null
            AutoReplyRule(id, pkg, o.optString("keyword").trim(), reply.take(MAX_REPLY), o.optBoolean("enabled", false))
        }.take(MAX_RULES)
    }.getOrDefault(emptyList())

    fun encode(rules: List<AutoReplyRule>): String = JSONArray().apply {
        rules.take(MAX_RULES).forEach { rule ->
            if (rule.id.isBlank() || !isSupportedPackage(rule.packageName) || rule.reply.isBlank()) return@forEach
            put(JSONObject()
                .put("id", rule.id.take(80))
                .put("packageName", rule.packageName.take(255))
                .put("keyword", rule.keyword.take(MAX_KEYWORD))
                .put("reply", rule.reply.take(MAX_REPLY))
                .put("enabled", rule.enabled))
        }
    }.toString()

    /** First enabled rule for the exact installed app; blank keyword means any notification from that app. */
    fun match(rules: List<AutoReplyRule>, packageName: String, title: String, text: String): AutoReplyRule? {
        if (!isSupportedPackage(packageName) || isSensitiveMessage(title, text)) return null
        val haystack = "$title\n$text"
        return rules.firstOrNull { rule ->
            rule.enabled && rule.packageName == packageName && rule.reply.isNotBlank() &&
                (rule.keyword.isBlank() || haystack.contains(rule.keyword, ignoreCase = true))
        }
    }

    /** Never auto-reply to authentication, account-security, or financial prompts. */
    fun isSensitiveMessage(title: String, text: String): Boolean {
        val content = "$title\n$text"
        return SENSITIVE_TERMS.any { content.contains(it, ignoreCase = true) }
    }

    private val SENSITIVE_TERMS = listOf(
        "verification code", "security code", "one-time code", "one time code", "passcode", "password", "passwd",
        "otp", "2fa", "two-factor", "two factor", "authentication code", "login code", "sign-in code", "signin code",
        "pin code", "your pin", "card number", "credit card", "debit card", "cvv", "cvc", "bank transfer",
        "wire transfer", "money transfer", "payment confirmation", "payment due", "pix", "boleto", "saldo pendiente",
        "código de verificación", "codigo de verificacion", "código de seguridad", "codigo de seguridad",
        "código de acceso", "codigo de acceso", "contraseña", "contrasena", "clave de acceso", "clave de seguridad",
        "código sms", "codigo sms", "código otp", "codigo otp", "verificación en dos pasos", "verificacion en dos pasos",
        "transferencia bancaria", "transferencia de dinero", "confirmación de pago", "confirmacion de pago",
        "pago pendiente", "datos de tarjeta", "número de tarjeta", "numero de tarjeta", "clave bancaria",
        "pin de tu tarjeta", "código pin", "codigo pin",
    )

    const val MAX_RULES = 100
    const val MAX_KEYWORD = 160
    const val MAX_REPLY = 500
}
