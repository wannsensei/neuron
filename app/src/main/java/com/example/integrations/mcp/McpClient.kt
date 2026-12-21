package com.example.integrations.mcp

import com.example.core.security.SecretRedactor
import com.example.core.security.UrlValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicInteger

data class McpDiscoveredTool(
    val name: String,
    val description: String,
    val inputSchemaJson: String,
)

sealed interface McpResult<out T> {
    data class Success<T>(val data: T) : McpResult<T>
    data class Failure(val message: String, val httpCode: Int? = null) : McpResult<Nothing>
}

/**
 * Lightweight MCP HTTP JSON-RPC 2.0 client supporting initialize, tools/list, and tools/call.
 * Treats all returned tool outputs strictly as untrusted data.
 */
class McpHttpClient(
    private val endpointUrl: String,
    private val bearerToken: String?,
    client: OkHttpClient = UrlValidator.hardenedPublicHttpClient(),
    private val maxResponseBytes: Long = UrlValidator.DEFAULT_MAX_RESPONSE_BYTES,
    private val enforcePublicEndpoint: Boolean = true,
    private val dnsResolver: (String) -> List<java.net.InetAddress> = { java.net.InetAddress.getAllByName(it).toList() },
) {
    private val seq = AtomicInteger(1)
    private val secrets = listOfNotNull(bearerToken)
    private val cleanUrl = endpointUrl.trim().trimEnd('/')
    private val hardenedClient: OkHttpClient = client.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .apply {
            if (enforcePublicEndpoint) {
                dns(UrlValidator.safeDns(dnsResolver))
            } else {
                dns(okhttp3.Dns.SYSTEM)
            }
        }
        .build()

    private suspend fun rpcCall(method: String, params: JSONObject = JSONObject()): McpResult<JSONObject> = withContext(Dispatchers.IO) {
        try {
            if (enforcePublicEndpoint) {
                val urlRes = UrlValidator.validatePublicHttpsEndpoint(cleanUrl)
                if (urlRes.isFailure) {
                    return@withContext McpResult.Failure(
                        SecretRedactor.redact(urlRes.exceptionOrNull()?.message ?: "Unsafe MCP URL", secrets),
                    )
                }
                val host = java.net.URI(cleanUrl).host.orEmpty()
                val dnsRes = UrlValidator.validateResolvedAddresses(host, dnsResolver)
                if (dnsRes.isFailure) {
                    return@withContext McpResult.Failure(
                        SecretRedactor.redact(dnsRes.exceptionOrNull()?.message ?: "Blocked MCP host IP", secrets),
                    )
                }
            }
            val payload = JSONObject()
                .put("jsonrpc", "2.0")
                .put("id", seq.getAndIncrement())
                .put("method", method)
                .put("params", params)
            val req = Request.Builder()
                .url(cleanUrl)
                .header("Accept", "application/json")
                .apply { if (!bearerToken.isNullOrBlank()) header("Authorization", "Bearer $bearerToken") }
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            hardenedClient.newCall(req).execute().use { resp ->
                if (resp.isRedirect || resp.code in 300..399) {
                    return@withContext McpResult.Failure(
                        message = SecretRedactor.redact("MCP HTTP ${resp.code}: redirects are blocked to prevent SSRF.", secrets),
                        httpCode = resp.code,
                    )
                }
                val raw = UrlValidator.readBoundedBody(resp.body, maxResponseBytes)
                if (!resp.isSuccessful) {
                    return@withContext McpResult.Failure(
                        message = SecretRedactor.redact("MCP HTTP ${resp.code}: ${raw.take(240)}", secrets),
                        httpCode = resp.code,
                    )
                }
                val json = JSONObject(raw)
                json.optJSONObject("error")?.let { err ->
                    return@withContext McpResult.Failure(SecretRedactor.redact(err.optString("message", "MCP error").take(240), secrets))
                }
                McpResult.Success(json.optJSONObject("result") ?: JSONObject())
            }
        } catch (e: Exception) {
            McpResult.Failure(SecretRedactor.redact(e.message ?: "MCP request failed", secrets))
        }
    }

    suspend fun initialize(): McpResult<String> {
        val params = JSONObject()
            .put("protocolVersion", "2024-11-05")
            .put("capabilities", JSONObject())
            .put("clientInfo", JSONObject().put("name", "NEURON-Android").put("version", com.example.BuildConfig.VERSION_NAME))
        return when (val r = rpcCall("initialize", params)) {
            is McpResult.Success -> {
                val serverName = r.data.optJSONObject("serverInfo")?.optString("name").orEmpty().ifBlank { "MCP Server" }
                McpResult.Success(serverName)
            }
            is McpResult.Failure -> r
        }
    }

    suspend fun listTools(): McpResult<List<McpDiscoveredTool>> {
        return when (val r = rpcCall("tools/list")) {
            is McpResult.Success -> {
                val arr = r.data.optJSONArray("tools")
                val tools = buildList {
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val t = arr.optJSONObject(i) ?: continue
                            val name = t.optString("name").takeIf { it.isNotBlank() } ?: continue
                            add(
                                McpDiscoveredTool(
                                    name = name,
                                    description = t.optString("description"),
                                    inputSchemaJson = t.optJSONObject("inputSchema")?.toString() ?: "{}",
                                ),
                            )
                        }
                    }
                }
                McpResult.Success(tools)
            }
            is McpResult.Failure -> r
        }
    }

    suspend fun callTool(name: String, argumentsJson: String): McpResult<String> {
        val argsObj = runCatching { JSONObject(argumentsJson) }.getOrDefault(JSONObject())
        val params = JSONObject().put("name", name).put("arguments", argsObj)
        return when (val r = rpcCall("tools/call", params)) {
            is McpResult.Success -> {
                val contentArr = r.data.optJSONArray("content")
                val text = if (contentArr != null && contentArr.length() > 0) {
                    (0 until contentArr.length()).mapNotNull { contentArr.optJSONObject(it)?.optString("text") }.joinToString("\n")
                } else {
                    r.data.toString()
                }
                McpResult.Success(text)
            }
            is McpResult.Failure -> r
        }
    }
}
