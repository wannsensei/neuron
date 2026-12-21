package com.example.core.security

/**
 * Redacts API keys, Authorization headers, bearer tokens, passwords, and high-entropy secrets
 * from logs, diagnostic exports, and user-facing error messages.
 */
object SecretRedactor {
    private val keyPatterns = listOf(
        Regex("""(?i)(authorization\s*[:=]\s*)(bearer\s+)?[A-Za-z0-9._\-+/=]{8,}"""),
        Regex("""(?i)(x-api-key\s*[:=]\s*)[A-Za-z0-9._\-+/=]{8,}"""),
        Regex("""(?i)(x-goog-api-key\s*[:=]\s*)[A-Za-z0-9._\-+/=]{8,}"""),
        Regex("""(?i)(api[_-]?key\s*[:=]\s*["']?)[A-Za-z0-9._\-+/=]{8,}["']?"""),
        Regex("""(?i)(password\s*[:=]\s*["']?)[^\s"',;}]+["']?"""),
        Regex("""(?i)(secret\s*[:=]\s*["']?)[A-Za-z0-9._\-+/=]{8,}["']?"""),
        Regex("""\bsk-[A-Za-z0-9_-]{12,}\b"""),
        Regex("""\bsk-ant-[A-Za-z0-9_-]{12,}\b"""),
        Regex("""\bAIza[A-Za-z0-9_-]{20,}\b"""),
        Regex("""\bghp_[A-Za-z0-9]{16,}\b"""),
        Regex("""(?i)([?&]key=)[A-Za-z0-9._\-]{8,}"""),
    )

    fun redact(input: String, knownSecrets: Collection<String> = emptyList()): String {
        var result = input
        for (secret in knownSecrets) {
            if (secret.length >= 6) {
                result = result.replace(secret, "[REDACTED]")
            }
        }
        keyPatterns.forEach { regex ->
            result = regex.replace(result) { match ->
                val group1 = if (match.groups.size > 1) match.groups[1]?.value else null
                if (!group1.isNullOrEmpty() && !match.value.startsWith("sk-") && !match.value.startsWith("AIza") && !match.value.startsWith("ghp_")) {
                    "${group1}[REDACTED]"
                } else {
                    "[REDACTED]"
                }
            }
        }
        return result
    }

    /** Detects likely secrets so the Memory engine warns before saving sensitive strings. */
    fun containsPotentialSecret(text: String): Boolean {
        return keyPatterns.any { it.containsMatchIn(text) }
    }
}
