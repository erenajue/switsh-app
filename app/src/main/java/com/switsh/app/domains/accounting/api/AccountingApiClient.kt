package com.switsh.app.domains.accounting.api

import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.switsh.app.domains.accounting.AccountingApiException
import com.switsh.app.domains.accounting.AccountingCurrency
import com.switsh.app.domains.accounting.AccountingErrorBody
import com.switsh.app.domains.accounting.AccountsOverviewView
import com.switsh.app.domains.accounting.HealthView
import com.switsh.app.domains.accounting.InternalCallerView
import com.switsh.app.domains.accounting.InternalTransferCreate
import com.switsh.app.domains.accounting.InternalTransferView
import com.switsh.app.domains.accounting.OpenAccountRequest
import com.switsh.app.domains.accounting.OpenedAccountView
import com.switsh.app.domains.accounting.OperationPageView
import com.switsh.app.domains.accounting.OperationQuery
import com.switsh.app.domains.accounting.StatementAcceptedView
import com.switsh.app.domains.accounting.StatementCreate
import com.switsh.app.domains.accounting.StatementDownload
import com.switsh.app.domains.accounting.StatementView
import com.switsh.app.domains.accounting.SubAccountCreate
import com.switsh.app.domains.accounting.SubAccountListView
import com.switsh.app.domains.accounting.SubAccountView
import com.switsh.app.domains.accounting.WalletLabelUpdate
import com.switsh.app.domains.accounting.WalletView
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.call.body
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.accept
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.gson.gson
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.UUID

/**
 * Ktor client for accounting-api.yml.
 *
 * Client and service JWTs have separate providers. Providers are called per request
 * so short-lived credentials are never cached. Internal endpoints can use a service
 * token or an explicitly configured development caller header.
 */
class AccountingApiClient(
    baseUrl: String,
    private val clientTokenProvider: suspend () -> String,
    private val serviceTokenProvider: (suspend () -> String)? = null,
    private val devServiceName: String? = null,
    engine: HttpClientEngine? = null,
    private val correlationIdProvider: () -> String = { UUID.randomUUID().toString() },
    allowInsecureHttp: Boolean = false,
) : AutoCloseable {
    private val base = baseUrl.trimEnd('/')
    private val baseUri = URI(base)
    private val gson: Gson = GsonBuilder().serializeNulls().create()

    init {
        require(baseUri.scheme == "https" || (allowInsecureHttp && baseUri.scheme == "http" && baseUri.host in LOOPBACK_HOSTS)) {
            "Accounting API requires HTTPS unless insecure HTTP is explicitly enabled for loopback"
        }
        require(devServiceName == null || DEV_SERVICE_NAME.matches(devServiceName)) {
            "Development service name may contain letters, digits, dot, underscore, and hyphen (up to 64 characters)"
        }
    }

    private val configure: HttpClientConfig<*>.() -> Unit = {
        expectSuccess = false
        install(ContentNegotiation) {
            gson {
                serializeNulls()
            }
        }
        install(HttpTimeout) {
            requestTimeoutMillis = TIMEOUT_MS
            connectTimeoutMillis = TIMEOUT_MS
            socketTimeoutMillis = TIMEOUT_MS
        }
    }

    private val client: HttpClient =
        if (engine != null) HttpClient(engine, configure) else HttpClient(OkHttp, configure)

    suspend fun getHealth(): HealthView = send {
        client.get("$base/healthz") { accept(ContentType.Application.Json) }
    }

    suspend fun getInternalCaller(correlationId: String = correlationIdProvider()): InternalCallerView {
        val auth = internalAuth()
        return send { client.get("$base/internal/v1/whoami") { internalRead(auth, correlationId) } }
    }

    suspend fun openAccount(
        request: OpenAccountRequest,
        correlationId: String = correlationIdProvider(),
    ): OpenedAccountView {
        val auth = internalAuth()
        return send {
            client.post("$base/internal/v1/accounts") {
                internalWrite(auth, correlationId)
                json(request)
            }
        }
    }

    suspend fun getAccounts(
        referenceCurrency: AccountingCurrency? = null,
        correlationId: String = correlationIdProvider(),
    ): AccountsOverviewView {
        val auth = clientAuth()
        return send {
            client.get("$base/v1/accounts") {
                clientRead(auth, correlationId)
                referenceCurrency?.let { parameter("reference_currency", it.name) }
            }
        }
    }

    suspend fun updateWalletLabel(
        walletId: String,
        label: String?,
        correlationId: String = correlationIdProvider(),
    ): WalletView {
        val auth = clientAuth()
        return send {
            client.patch("$base/v1/wallets/${segment(walletId)}") {
                clientWrite(auth, correlationId)
                json(WalletLabelUpdate(label))
            }
        }
    }

    suspend fun createSubAccount(
        request: SubAccountCreate,
        correlationId: String = correlationIdProvider(),
    ): SubAccountView {
        val auth = clientAuth()
        return send {
            client.post("$base/v1/sub-accounts") {
                clientWrite(auth, correlationId)
                json(request)
            }
        }
    }

    suspend fun listSubAccounts(correlationId: String = correlationIdProvider()): SubAccountListView {
        val auth = clientAuth()
        return send { client.get("$base/v1/sub-accounts") { clientRead(auth, correlationId) } }
    }

    suspend fun createInternalTransfer(
        request: InternalTransferCreate,
        correlationId: String = correlationIdProvider(),
    ): InternalTransferView {
        val auth = clientAuth()
        return send {
            client.post("$base/v1/internal-transfers") {
                clientWrite(auth, correlationId)
                json(request)
            }
        }
    }

    suspend fun listOperations(
        query: OperationQuery,
        correlationId: String = correlationIdProvider(),
    ): OperationPageView {
        val auth = clientAuth()
        return send {
            client.get("$base/v1/operations") {
                clientRead(auth, correlationId)
                parameter("start_date", query.startDate)
                parameter("end_date", query.endDate)
                query.currency?.let { parameter("currency", it.name) }
                query.types.forEach { parameter("type", it.name) }
                query.merchant?.let { parameter("merchant", it) }
                query.category?.let { parameter("category", it) }
                query.cursor?.let { parameter("cursor", it) }
                query.limit?.let { parameter("limit", it) }
            }
        }
    }

    suspend fun createStatement(
        request: StatementCreate,
        acceptLanguage: String? = null,
        correlationId: String = correlationIdProvider(),
    ): StatementAcceptedView {
        val auth = clientAuth()
        return send {
            client.post("$base/v1/statements") {
                clientWrite(auth, correlationId)
                acceptLanguage?.let { header(HttpHeaders.AcceptLanguage, it) }
                json(request)
            }
        }
    }

    suspend fun getStatement(
        statementId: String,
        correlationId: String = correlationIdProvider(),
    ): StatementView {
        val auth = clientAuth()
        return send {
            client.get("$base/v1/statements/${segment(statementId)}") { clientRead(auth, correlationId) }
        }
    }

    suspend fun downloadStatement(
        statementId: String,
        correlationId: String = correlationIdProvider(),
    ): StatementDownload {
        val auth = clientAuth()
        val response = client.get("$base/v1/statements/${segment(statementId)}/file") {
            clientRead(auth, correlationId)
            header(HttpHeaders.Accept, "application/pdf, text/csv")
        }
        if (!response.status.isSuccess()) throw apiException(response)
        return StatementDownload(
            bytes = response.body(),
            contentType = response.headers[HttpHeaders.ContentType],
            contentDisposition = response.headers[HttpHeaders.ContentDisposition],
            digest = response.headers["Digest"],
        )
    }

    override fun close() = client.close()

    private fun HttpRequestBuilder.clientRead(authorization: String, correlationId: String) {
        header(HttpHeaders.Authorization, authorization)
        header(CORRELATION_ID, correlationId)
        accept(ContentType.Application.Json)
    }

    private fun HttpRequestBuilder.clientWrite(authorization: String, correlationId: String) {
        clientRead(authorization, correlationId)
    }

    private fun HttpRequestBuilder.internalRead(auth: AuthHeader, correlationId: String) {
        header(auth.name, auth.value)
        header(CORRELATION_ID, correlationId)
        accept(ContentType.Application.Json)
    }

    private fun HttpRequestBuilder.internalWrite(auth: AuthHeader, correlationId: String) {
        internalRead(auth, correlationId)
    }

    private suspend fun internalAuth(): AuthHeader {
        val tokenProvider = serviceTokenProvider
        if (tokenProvider != null) {
            return AuthHeader(HttpHeaders.Authorization, "Bearer ${requireToken(tokenProvider())}")
        } else {
            val serviceName = devServiceName
                ?: error("Configure a service token provider or an explicit development service name for internal API operations")
            return AuthHeader(DEV_SERVICE_HEADER, serviceName)
        }
    }

    private suspend fun clientAuth(): String = "Bearer ${requireToken(clientTokenProvider())}"

    private fun HttpRequestBuilder.json(body: Any) {
        contentType(ContentType.Application.Json)
        setBody(body)
    }

    private suspend inline fun <reified T> send(crossinline call: suspend () -> HttpResponse): T {
        val response = call()
        if (response.status.isSuccess()) return response.body()
        throw apiException(response)
    }

    private suspend fun apiException(response: HttpResponse): AccountingApiException {
        val body = runCatching { gson.fromJson(response.bodyAsText(), AccountingErrorBody::class.java) }.getOrNull()
        return AccountingApiException(response.status.value, body?.error)
    }

    private fun requireToken(token: String): String =
        token.takeIf(String::isNotBlank) ?: error("Accounting API token provider returned a blank token")

    private fun segment(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")

    private data class AuthHeader(val name: String, val value: String)

    private companion object {
        const val TIMEOUT_MS = 10_000L
        const val CORRELATION_ID = "X-Correlation-Id"
        const val DEV_SERVICE_HEADER = "X-Dev-Service"
        val LOOPBACK_HOSTS = setOf("localhost", "127.0.0.1", "::1")
        val DEV_SERVICE_NAME = Regex("[A-Za-z0-9._-]{1,64}")
    }
}
