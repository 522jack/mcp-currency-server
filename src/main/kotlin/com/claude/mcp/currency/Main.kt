package com.claude.mcp.currency

import io.github.oshai.kotlinlogging.KotlinLogging
import io.ktor.client.*
import io.ktor.client.engine.cio.*
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.plugins.logging.*
import io.ktor.serialization.kotlinx.json.*
import kotlinx.coroutines.runBlocking

private val logger = KotlinLogging.logger {}

fun main(args: Array<String>) = runBlocking {
    logger.info { "Starting Currency MCP Server v1.0.0" }

    val transport = args.firstOrNull() ?: "stdio"
    val port = args.getOrNull(1)?.toIntOrNull() ?: 3000

    // Create HTTP client
    val httpClient = HttpClient(CIO) {
        install(ContentNegotiation) {
            json()
        }
        install(Logging) {
            level = LogLevel.INFO
        }
    }

    // Create currency service
    val currencyService = CurrencyService(httpClient)

    // Create MCP handler
    val mcpHandler = McpServerHandler(currencyService)

    // Start appropriate transport
    when (transport.lowercase()) {
        "stdio" -> {
            logger.info { "Starting in STDIO mode" }
            val stdioTransport = StdioTransport(mcpHandler)
            stdioTransport.start()
        }
        "sse", "http" -> {
            logger.info { "Starting in SSE/HTTP mode on port $port" }
            val sseTransport = SseTransport(mcpHandler, port)
            sseTransport.start()
        }
        else -> {
            logger.error { "Unknown transport: $transport. Use 'stdio' or 'sse'" }
            return@runBlocking
        }
    }
}