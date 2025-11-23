package com.claude.mcp.currency

import io.github.oshai.kotlinlogging.KotlinLogging
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.cio.*
import io.ktor.server.engine.*
import io.ktor.server.plugins.cors.routing.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import java.util.*

private val logger = KotlinLogging.logger {}

/**
 * SSE (Server-Sent Events) Transport for Currency MCP Server
 * Provides HTTP-based communication for Android and web clients
 */
class SseTransport(
    private val handler: McpServerHandler,
    private val port: Int = 3000
) {
    private val sessions = mutableMapOf<String, Channel<String>>()

    suspend fun start() {
        logger.info { "Starting SSE transport on port $port" }

        embeddedServer(CIO, port = port) {
            install(CORS) {
                anyHost()
                allowHeader(HttpHeaders.ContentType)
                allowHeader(HttpHeaders.Authorization)
                allowHeader("X-Session-Id")
                allowMethod(HttpMethod.Post)
                allowMethod(HttpMethod.Get)
                allowMethod(HttpMethod.Options)
            }

            routing {
                // Health check endpoint
                get("/health") {
                    call.respondText("OK", ContentType.Text.Plain, HttpStatusCode.OK)
                }

                // Server info endpoint
                get("/info") {
                    call.respond(
                        mapOf(
                            "name" to "currency-mcp-server",
                            "version" to "1.0.0",
                            "transport" to "SSE",
                            "endpoints" to listOf("/health", "/info", "/mcp", "/sse", "/message", "/sessions")
                        )
                    )
                }

                // SSE endpoint for bidirectional MCP communication
                get("/sse") {
                    val sessionId = UUID.randomUUID().toString()
                    val channel = Channel<String>(Channel.UNLIMITED)
                    sessions[sessionId] = channel

                    logger.info { "New SSE session: $sessionId (total: ${sessions.size})" }

                    try {
                        call.response.cacheControl(CacheControl.NoCache(null))
                        call.response.header(HttpHeaders.ContentType, "text/event-stream")
                        call.response.header(HttpHeaders.Connection, "keep-alive")
                        call.response.header("X-Accel-Buffering", "no")

                        // Send session ID
                        call.respondTextWriter {
                            write("data: {\"type\":\"session\",\"sessionId\":\"$sessionId\"}\n\n")
                            flush()

                            // Send events from channel
                            channel.receiveAsFlow().collect { message ->
                                write("data: $message\n\n")
                                flush()
                            }
                        }
                    } catch (e: Exception) {
                        logger.error(e) { "Error in SSE session $sessionId" }
                    } finally {
                        sessions.remove(sessionId)
                        channel.close()
                        logger.info { "SSE session closed: $sessionId (remaining: ${sessions.size})" }
                    }
                }

                // Simple JSON-RPC endpoint (stateless) - for quick requests
                post("/mcp") {
                    try {
                        val requestBody = call.receiveText()
                        logger.debug { "Received MCP request: ${requestBody.take(100)}..." }

                        val response = handler.handleRequest(requestBody)

                        call.respondText(
                            response,
                            ContentType.Application.Json,
                            HttpStatusCode.OK
                        )
                    } catch (e: Exception) {
                        logger.error(e) { "Error processing MCP request" }
                        call.respond(HttpStatusCode.InternalServerError, mapOf("error" to (e.message ?: "Unknown error")))
                    }
                }

                // POST endpoint for sending MCP messages (SSE-based)
                post("/message") {
                    val sessionId = call.request.header("X-Session-Id")
                    if (sessionId == null) {
                        call.respond(HttpStatusCode.BadRequest, mapOf("error" to "Missing X-Session-Id header"))
                        return@post
                    }

                    val channel = sessions[sessionId]
                    if (channel == null) {
                        call.respond(HttpStatusCode.NotFound, mapOf("error" to "Session not found"))
                        return@post
                    }

                    try {
                        val requestBody = call.receiveText()
                        logger.debug { "Received message in session $sessionId: ${requestBody.take(100)}..." }

                        val response = handler.handleRequest(requestBody)
                        channel.send(response)

                        call.respond(HttpStatusCode.OK, mapOf("status" to "sent"))
                    } catch (e: Exception) {
                        logger.error(e) { "Error processing message" }
                        call.respond(HttpStatusCode.InternalServerError, mapOf("error" to (e.message ?: "Unknown error")))
                    }
                }

                // List active sessions (for debugging)
                get("/sessions") {
                    call.respond(
                        mapOf(
                            "sessions" to sessions.keys.toList(),
                            "count" to sessions.size
                        )
                    )
                }
            }
        }.start(wait = true)
    }
}