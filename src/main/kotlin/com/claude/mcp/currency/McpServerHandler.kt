package com.claude.mcp.currency

import com.claude.mcp.currency.protocol.*
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*

private val logger = KotlinLogging.logger {}

/**
 * MCP Server Handler for Currency Service
 */
class McpServerHandler(
    private val currencyService: CurrencyService
) {
    private val json = Json {
        prettyPrint = false
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private var initialized = false

    suspend fun handleRequest(requestText: String): String {
        logger.debug { "Received request: $requestText" }

        return try {
            val request = json.decodeFromString<JsonRpcRequest>(requestText)
            val response = processRequest(request)
            json.encodeToString(response)
        } catch (e: Exception) {
            logger.error(e) { "Error processing request" }
            json.encodeToString(createParseErrorResponse(e.message))
        }
    }

    private suspend fun processRequest(request: JsonRpcRequest): JsonRpcResponse {
        logger.info { "Processing method: ${request.method}" }

        return when (request.method) {
            McpMethods.INITIALIZE -> handleInitialize(request)
            McpMethods.TOOLS_LIST -> handleToolsList(request)
            McpMethods.TOOLS_CALL -> handleToolsCall(request)
            McpMethods.RESOURCES_LIST -> handleResourcesList(request)
            McpMethods.PROMPTS_LIST -> handlePromptsList(request)
            McpMethods.PING -> handlePing(request)
            else -> createMethodNotFoundResponse(request.id, request.method)
        }
    }

    private fun handleInitialize(request: JsonRpcRequest): JsonRpcResponse {
        logger.info { "Initializing MCP server" }
        initialized = true

        val result = InitializeResult(
            protocolVersion = "2024-11-05",
            capabilities = ServerCapabilities(
                tools = ToolsCapability(listChanged = false),
                resources = ResourcesCapability(subscribe = false, listChanged = false),
                prompts = PromptsCapability(listChanged = false)
            ),
            serverInfo = Implementation(
                name = "currency-mcp-server",
                version = "1.0.0"
            ),
            instructions = "MCP Server for getting currency exchange rates based on country code. Accepts ISO 3166-1 alpha-2 country codes and provides current exchange rates."
        )

        return JsonRpcResponse(
            id = request.id,
            result = json.encodeToJsonElement(result)
        )
    }

    private fun handleToolsList(request: JsonRpcRequest): JsonRpcResponse {
        if (!initialized) return createNotInitializedError(request.id)

        val tools = listOf(
            Tool(
                name = "get_currency_by_country",
                description = "Get currency exchange rate for a country. Accepts ISO 3166-1 alpha-2 country code (e.g., 'US', 'GB', 'RU') and returns the country's currency and current exchange rate to a target currency (default: USD).",
                inputSchema = buildJsonObject {
                    put("type", "object")
                    put("properties", buildJsonObject {
                        put("country_code", buildJsonObject {
                            put("type", "string")
                            put("description", "ISO 3166-1 alpha-2 country code (e.g., 'US', 'GB', 'RU', 'JP', 'DE')")
                        })
                        put("target_currency", buildJsonObject {
                            put("type", "string")
                            put("description", "Target currency code for conversion (e.g., 'USD', 'EUR', 'GBP')")
                            put("default", "USD")
                        })
                    })
                    put("required", buildJsonArray {
                        add("country_code")
                    })
                }
            )
        )

        val result = ToolsListResult(tools)
        return JsonRpcResponse(
            id = request.id,
            result = json.encodeToJsonElement(result)
        )
    }

    private suspend fun handleToolsCall(request: JsonRpcRequest): JsonRpcResponse {
        if (!initialized) return createNotInitializedError(request.id)

        val params = request.params ?: return createInvalidParamsResponse(request.id, "Missing params")

        val callRequest = try {
            json.decodeFromJsonElement<CallToolRequest>(params)
        } catch (e: Exception) {
            return createInvalidParamsResponse(request.id, "Invalid params: ${e.message}")
        }

        val result = when (callRequest.name) {
            "get_currency_by_country" -> executeGetCurrencyByCountry(callRequest.arguments)
            else -> errorResult("Unknown tool: ${callRequest.name}")
        }

        return JsonRpcResponse(
            id = request.id,
            result = json.encodeToJsonElement(result)
        )
    }

    private suspend fun executeGetCurrencyByCountry(arguments: JsonObject?): CallToolResult {
        val countryCode = arguments?.get("country_code")?.jsonPrimitive?.contentOrNull
            ?: return errorResult("country_code parameter is required")

        val targetCurrency = arguments.get("target_currency")?.jsonPrimitive?.contentOrNull ?: "USD"

        return currencyService.getCurrencyByCountry(countryCode, targetCurrency).fold(
            onSuccess = { successResult(it) },
            onFailure = { errorResult("Error: ${it.message}") }
        )
    }

    private fun handleResourcesList(request: JsonRpcRequest): JsonRpcResponse {
        if (!initialized) return createNotInitializedError(request.id)

        return JsonRpcResponse(
            id = request.id,
            result = json.encodeToJsonElement(ResourcesListResult(resources = emptyList()))
        )
    }

    private fun handlePromptsList(request: JsonRpcRequest): JsonRpcResponse {
        if (!initialized) return createNotInitializedError(request.id)

        return JsonRpcResponse(
            id = request.id,
            result = json.encodeToJsonElement(PromptsListResult(prompts = emptyList()))
        )
    }

    private fun handlePing(request: JsonRpcRequest): JsonRpcResponse {
        return JsonRpcResponse(
            id = request.id,
            result = JsonObject(emptyMap())
        )
    }

    // Error response helpers

    private fun createNotInitializedError(id: JsonElement?): JsonRpcResponse {
        return JsonRpcResponse(
            id = id,
            error = JsonRpcError(
                code = ErrorCodes.INTERNAL_ERROR,
                message = "Server not initialized. Call initialize first."
            )
        )
    }

    private fun createParseErrorResponse(message: String?): JsonRpcResponse {
        return JsonRpcResponse(
            error = JsonRpcError(
                code = ErrorCodes.PARSE_ERROR,
                message = "Parse error: $message"
            )
        )
    }

    private fun createMethodNotFoundResponse(id: JsonElement?, method: String): JsonRpcResponse {
        return JsonRpcResponse(
            id = id,
            error = JsonRpcError(
                code = ErrorCodes.METHOD_NOT_FOUND,
                message = "Method not found: $method"
            )
        )
    }

    private fun createInvalidParamsResponse(id: JsonElement?, message: String): JsonRpcResponse {
        return JsonRpcResponse(
            id = id,
            error = JsonRpcError(
                code = ErrorCodes.INVALID_PARAMS,
                message = message
            )
        )
    }

    companion object {
        fun successResult(text: String) = CallToolResult(
            content = listOf(ToolContent(type = "text", text = text)),
            isError = false
        )

        fun errorResult(message: String) = CallToolResult(
            content = listOf(ToolContent(type = "text", text = message)),
            isError = true
        )
    }
}