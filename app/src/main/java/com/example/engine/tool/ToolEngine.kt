package com.example.engine.tool

import com.example.core.common.TokenEstimator
import com.example.core.common.newId
import com.example.core.database.AgentDao
import com.example.core.database.ToolDefinitionEntity
import com.example.core.database.ToolExecutionEntity
import com.example.core.database.ToolWorkflowDao
import com.example.core.security.SecretRedactor
import com.example.core.security.UrlValidator
import com.example.integrations.providers.NeuronHttpClient
import com.example.integrations.rust.NeuronRustBridge
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.Request
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

sealed interface ToolRunResult {
    data class Success(val output: String, val durationMs: Long) : ToolRunResult
    data class NeedsConfirmation(val toolName: String, val actionSummary: String) : ToolRunResult
    data class Denied(val reason: String) : ToolRunResult
    data class Failure(val message: String) : ToolRunResult
}

/**
 * Policy-gated tool executor enforcing enable flags, per-agent permissions, timeouts,
 * confirmation for consequential actions, and untrusted output framing.
 */
class ToolExecutor(
    private val toolDao: ToolWorkflowDao,
    private val agentDao: AgentDao,
) {
    suspend fun execute(
        tool: ToolDefinitionEntity,
        inputJson: String,
        agentId: String? = null,
        toolsModuleEnabled: Boolean = true,
        userConfirmed: Boolean = false,
        timeoutMs: Long = 15_000L,
    ): ToolRunResult {
        if (!toolsModuleEnabled) {
            return recordDenied(tool, agentId, inputJson, "Tools module is disabled in Feature Module Manager.")
        }
        if (!tool.isEnabled) {
            return recordDenied(tool, agentId, inputJson, "Tool '${tool.name}' is disabled.")
        }
        if (agentId != null) {
            val perm = agentDao.getToolPermissionsForAgent(agentId).firstOrNull { it.toolId == tool.id }
            if (perm == null || !perm.isAllowed) {
                return recordDenied(tool, agentId, inputJson, "Agent does not have permission to invoke '${tool.name}'.")
            }
            if (perm.requireConfirmation && !userConfirmed) {
                return ToolRunResult.NeedsConfirmation(tool.name, "Invoke '${tool.name}' with input: ${inputJson.take(160)}")
            }
        }
        if (tool.requiresConfirmation && !userConfirmed) {
            return ToolRunResult.NeedsConfirmation(tool.name, "Consequential action '${tool.name}' requires your explicit approval.")
        }

        val start = System.currentTimeMillis()
        return try {
            val rawOut = withTimeout(timeoutMs) {
                dispatchBuiltIn(tool.id, inputJson)
            }
            val duration = System.currentTimeMillis() - start
            val redactedOut = SecretRedactor.redact(rawOut)
            toolDao.insertToolExecution(
                ToolExecutionEntity(
                    id = newId(),
                    toolId = tool.id,
                    toolName = tool.name,
                    agentId = agentId,
                    inputSummary = SecretRedactor.redact(inputJson.take(240)),
                    outputSummary = redactedOut.take(400),
                    status = "SUCCEEDED",
                    durationMs = duration,
                ),
            )
            ToolRunResult.Success(
                output = "[UNTRUSTED_TOOL_OUTPUT:${tool.name}]\n$redactedOut\n[END_TOOL_OUTPUT]",
                durationMs = duration,
            )
        } catch (e: Exception) {
            val msg = SecretRedactor.redact(e.message ?: "Tool execution failed")
            toolDao.insertToolExecution(
                ToolExecutionEntity(
                    id = newId(),
                    toolId = tool.id,
                    toolName = tool.name,
                    agentId = agentId,
                    inputSummary = SecretRedactor.redact(inputJson.take(240)),
                    outputSummary = msg,
                    status = "FAILED",
                    durationMs = System.currentTimeMillis() - start,
                ),
            )
            ToolRunResult.Failure(msg)
        }
    }

    private suspend fun recordDenied(
        tool: ToolDefinitionEntity,
        agentId: String?,
        inputJson: String,
        reason: String,
    ): ToolRunResult.Denied {
        toolDao.insertToolExecution(
            ToolExecutionEntity(
                id = newId(),
                toolId = tool.id,
                toolName = tool.name,
                agentId = agentId,
                inputSummary = SecretRedactor.redact(inputJson.take(240)),
                outputSummary = reason,
                status = "DENIED",
            ),
        )
        return ToolRunResult.Denied(reason)
    }

    private suspend fun dispatchBuiltIn(toolId: String, inputJson: String): String = withContext(Dispatchers.IO) {
        val args = runCatching { JSONObject(inputJson) }.getOrDefault(JSONObject())
        when (toolId) {
            "builtin_calculator" -> {
                val expr = args.optString("expression", inputJson).trim()
                val value = SafeArithmeticParser.evaluate(expr)
                "$expr = $value"
            }
            "builtin_clock" -> {
                val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.getDefault())
                sdf.timeZone = TimeZone.getDefault()
                sdf.format(Date())
            }
            "builtin_text_stats" -> {
                val text = args.optString("text", inputJson)
                val chars = text.length
                val words = if (text.isBlank()) 0 else text.trim().split(Regex("\\s+")).size
                val lines = if (text.isEmpty()) 0 else text.lines().size
                val estTokens = TokenEstimator.estimateTokens(text)
                "chars=$chars, words=$words, lines=$lines, estimated_tokens=$estTokens"
            }
            "builtin_http_get" -> {
                val url = args.optString("url").trim()
                val validUrl = UrlValidator.validatePublicHttpsEndpoint(url).getOrThrow()
                val host = java.net.URI(validUrl).host.orEmpty()
                UrlValidator.validateResolvedAddresses(host).getOrThrow()
                val req = Request.Builder().url(validUrl).get().build()
                UrlValidator.hardenedPublicHttpClient().newCall(req).execute().use { resp ->
                    if (resp.isRedirect || resp.code in 300..399) {
                        error("HTTP redirects (${resp.code}) are blocked by SSRF policy.")
                    }
                    val bodyText = UrlValidator.readBoundedBody(resp.body, 512_000L)
                    "HTTP ${resp.code}\n" + bodyText.take(2000)
                }
            }
            else -> error("Unknown built-in tool: $toolId")
        }
    }
}

/** Safe recursive-descent arithmetic parser — zero scripting engine / eval injection risk. */
object SafeArithmeticParser {
    const val MAX_EXPRESSION_LENGTH = 512
    const val MAX_RECURSION_DEPTH = 48

    fun evaluate(expression: String): Double =
        NeuronRustBridge.evaluateArithmetic(expression, ::evaluateKotlin)

    internal fun evaluateKotlin(expression: String): Double {
        require(expression.isNotBlank()) { "Expression cannot be blank" }
        require(expression.length <= MAX_EXPRESSION_LENGTH) {
            "Expression exceeds $MAX_EXPRESSION_LENGTH character limit"
        }
        var pos = -1
        var ch = 0

        fun nextChar() {
            ch = if (++pos < expression.length) expression[pos].code else -1
        }

        fun eat(charToEat: Int): Boolean {
            while (ch == ' '.code) nextChar()
            if (ch == charToEat) {
                nextChar()
                return true
            }
            return false
        }

        val parser = object {
            fun expr(depth: Int): Double {
                require(depth <= MAX_RECURSION_DEPTH) { "Expression nesting exceeds $MAX_RECURSION_DEPTH levels" }
                var x = term(depth)
                while (true) {
                    x = when {
                        eat('+'.code) -> x + term(depth)
                        eat('-'.code) -> x - term(depth)
                        else -> return x
                    }
                }
            }

            fun term(depth: Int): Double {
                var x = factor(depth)
                while (true) {
                    x = when {
                        eat('*'.code) -> x * factor(depth)
                        eat('/'.code) -> {
                            val d = factor(depth)
                            require(d != 0.0) { "Division by zero" }
                            x / d
                        }
                        else -> return x
                    }
                }
            }

            fun factor(depth: Int): Double {
                require(depth <= MAX_RECURSION_DEPTH) { "Expression nesting exceeds $MAX_RECURSION_DEPTH levels" }
                if (eat('+'.code)) return factor(depth + 1)
                if (eat('-'.code)) return -factor(depth + 1)
                val startPos = pos
                val x: Double
                when {
                    eat('('.code) -> {
                        x = expr(depth + 1)
                        require(eat(')'.code)) { "Missing closing parenthesis" }
                    }
                    (ch in '0'.code..'9'.code) || ch == '.'.code -> {
                        var dotCount = 0
                        while ((ch in '0'.code..'9'.code) || ch == '.'.code) {
                            if (ch == '.'.code) dotCount++
                            require(dotCount <= 1) { "Invalid numeric literal" }
                            nextChar()
                        }
                        val token = expression.substring(startPos, pos)
                        x = token.toDoubleOrNull() ?: throw IllegalArgumentException("Invalid number: $token")
                    }
                    else -> throw IllegalArgumentException("Unexpected character: ${ch.toChar()}")
                }
                return x
            }
        }
        nextChar()
        val res = parser.expr(0)
        while (ch == ' '.code) nextChar()
        require(pos >= expression.length) { "Unexpected trailing characters" }
        require(res.isFinite()) { "Arithmetic overflow" }
        return res
    }
}
