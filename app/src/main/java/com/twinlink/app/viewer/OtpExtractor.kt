package com.twinlink.app.viewer

object OtpExtractor {
    private val contextOtpRegex = Regex(
        pattern = "(?i)(?:otp|code|pin|verification|passcode|password|token)[^0-9]{0,20}(\\d{4,8})\\b"
    )
    private val reverseContextOtpRegex = Regex(
        pattern = "\\b(\\d{4,8})\\b[^0-9]{0,25}(?i)(?:is your|is the|otp|verification|code|pin|valid for)"
    )
    private val standaloneOtpRegex = Regex("\\b(\\d{4,8})\\b")

    fun extractOtp(messageBody: String): String? {
        if (messageBody.isBlank()) return null

        contextOtpRegex.find(messageBody)?.groupValues?.getOrNull(1)?.let { return it }
        reverseContextOtpRegex.find(messageBody)?.groupValues?.getOrNull(1)?.let { return it }

        val lower = messageBody.lowercase()
        val hasOtpHint = lower.contains("otp") ||
            lower.contains("verify") ||
            lower.contains("code") ||
            lower.contains("login") ||
            lower.contains("bank") ||
            lower.contains("txn") ||
            lower.contains("password")

        if (hasOtpHint) {
            return standaloneOtpRegex.find(messageBody)?.groupValues?.getOrNull(1)
        }
        return null
    }
}
