package dev.radar.bot

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.net.UnknownHostException
import java.net.http.HttpConnectTimeoutException
import java.net.http.HttpTimeoutException
import java.util.concurrent.CompletionException
import javax.net.ssl.SSLHandshakeException
import kotlin.test.*

class BotGatewayClassificationTest {
    @Test fun transportFailuresKeepOnlySafeCategoriesAndOperations() {
        val cases = listOf(
            UnknownHostException("sensitive-host") to BotFailureCategory.DNS,
            SSLHandshakeException("sensitive-certificate") to BotFailureCategory.TLS,
            HttpConnectTimeoutException("sensitive-connect") to BotFailureCategory.CONNECT_TIMEOUT,
            HttpTimeoutException("sensitive-url") to BotFailureCategory.REQUEST_TIMEOUT,
            java.io.IOException("sensitive-network") to BotFailureCategory.NETWORK,
        )
        for ((cause, expected) in cases) {
            val error = botTransportFailure(CompletionException(cause), BotOperation.POLL)
            assertEquals(expected, error.category)
            assertEquals(BotOperation.POLL, error.operation)
            assertNull(error.cause)
            assertFalse(Json.encodeToString(error.failure(BotOperation.POLL, 3)).contains("sensitive"))
        }
    }
    @Test fun telegramDescriptionsAreWhitelistedAndNeverRetained() {
        fun error(description: String, code: Int = 400) = assertFailsWith<BotApiException> {
            decodeBotResponse(code, """{"ok":false,"error_code":$code,"description":"$description"}""".toByteArray())
        }
        assertEquals(BotApiReason.EDIT_NOT_MODIFIED, error("Bad Request: message is not modified: synthetic sensitive text").reason)
        assertEquals(BotApiReason.EDIT_NOT_FOUND, error("Bad Request: message to edit not found").reason)
        assertEquals(BotApiReason.EDIT_NOT_EDITABLE, error("Bad Request: message can't be edited").reason)
        val webhook = error("Conflict: can't use getUpdates method while webhook is active; synthetic sensitive text", 409)
        assertEquals(BotApiReason.WEBHOOK_CONFLICT, webhook.reason)
        assertFalse(webhook.failure(BotOperation.POLL, 3).message.contains("sensitive"))
        assertEquals(BotApiReason.GENERAL, error("Bad Request: unrelated sensitive detail").reason)
    }
}
