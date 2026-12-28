package com.switsh.clients

import com.switsh.app.domains.accounting.AccountingApiException
import com.switsh.app.domains.accounting.AccountingCurrency
import com.switsh.app.domains.accounting.AccountingTier
import com.switsh.app.domains.accounting.InternalTransferCreate
import com.switsh.app.domains.accounting.OpenAccountRequest
import com.switsh.app.domains.accounting.OperationQuery
import com.switsh.app.domains.accounting.OperationType
import com.switsh.app.domains.accounting.SubAccountCreate
import com.switsh.app.domains.accounting.StatementCreate
import com.switsh.app.domains.accounting.StatementCurrency
import com.switsh.app.domains.accounting.StatementFormat
import com.switsh.app.domains.accounting.CurrencyFilter
import com.switsh.app.domains.accounting.api.AccountingApiClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountingApiClientTest {
    private val json = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())

    @Test
    fun getAccountsUsesFreshClientTokenAndQueryParameters() = runTest {
        val requests = mutableListOf<HttpRequestData>()
        var tokenIndex = 0
        val client = AccountingApiClient(
            "https://accounts.example.com",
            clientTokenProvider = { "client-${++tokenIndex}" },
            engine = MockEngine { request ->
                requests += request
                respond(
                    """{"profile_id":"p1","wallets":[],"sub_accounts":[],"reference_currency":"CDF","consolidated_total":null,"fx_rate":null,"fx_rate_date":null}""",
                    HttpStatusCode.OK,
                    json,
                )
            },
            correlationIdProvider = { "correlation-1" },
        )

        client.getAccounts(AccountingCurrency.CDF)
        client.getAccounts(AccountingCurrency.USD)

        assertEquals(2, tokenIndex)
        assertEquals("Bearer client-1", requests[0].headers[HttpHeaders.Authorization])
        assertEquals("Bearer client-2", requests[1].headers[HttpHeaders.Authorization])
        assertEquals("correlation-1", requests[0].headers["X-Correlation-Id"])
        assertTrue(requests[0].url.toString().contains("reference_currency=CDF"))
        client.close()
    }

    @Test
    fun openAccountUsesServiceCredentialsAndCorrelationId() = runTest {
        var seen: HttpRequestData? = null
        val client = AccountingApiClient(
            "https://accounts.example.com",
            clientTokenProvider = { "client-token" },
            serviceTokenProvider = { "service-token" },
            engine = MockEngine { request ->
                seen = request
                respond(
                    """{"profile_id":"p1","wallets":[{"id":"w1","currency":"USD","label":"Dollar","iban":"CD64SW0010000100000000001"}]}""",
                    HttpStatusCode.Created,
                    json,
                )
            },
            correlationIdProvider = { "open-correlation" },
        )

        val opened = client.openAccount(
            OpenAccountRequest(
                customerId = "customer-1",
                clientNumber = "SW-0001",
                fullName = "A Person",
                tier = AccountingTier.TIER_1,
            ),
        )

        assertEquals("p1", opened.profileId)
        assertEquals("https://accounts.example.com/internal/v1/accounts", seen!!.url.toString())
        assertEquals("Bearer service-token", seen!!.headers[HttpHeaders.Authorization])
        assertEquals("open-correlation", seen!!.headers["X-Correlation-Id"])
        client.close()
    }

    @Test
    fun updateWalletLabelSerializesNullToResetTheLabel() = runTest {
        var seen: HttpRequestData? = null
        val client = AccountingApiClient(
            "https://accounts.example.com",
            clientTokenProvider = { "client-token" },
            engine = MockEngine { request ->
                seen = request
                respond(
                    """{"id":"w1","kind":"WALLET","currency":"USD","label":"Dollar américain","iban":"CD64SW0010000100000000001","ledger_balance":"0.00","held_balance":"0.00","available_balance":"0.00"}""",
                    HttpStatusCode.OK,
                    json,
                )
            },
        )

        client.updateWalletLabel("wallet-1", null)

        assertEquals("""{"label":null}""", (seen!!.body as TextContent).text)
        client.close()
    }

    @Test
    fun internalDevelopmentModeUsesConfiguredCallerHeader() = runTest {
        var seen: HttpRequestData? = null
        val client = AccountingApiClient(
            "https://accounts.example.com",
            clientTokenProvider = { "client-token" },
            devServiceName = "switsh-onboarding",
            engine = MockEngine { request ->
                seen = request
                respond(
                    """{"service":"switsh-onboarding","dev_auth":true}""",
                    HttpStatusCode.OK,
                    json
                )
            },
        )

        val caller = client.getInternalCaller()

        assertEquals("switsh-onboarding", caller.service)
        assertEquals("switsh-onboarding", seen!!.headers["X-Dev-Service"])
        assertNull(seen!!.headers[HttpHeaders.Authorization])
        client.close()
    }

    @Test
    fun writesCarryCorrelationAndInternalTransferMatchesBodyContract() = runTest {
        var seen: HttpRequestData? = null
        val client = AccountingApiClient(
            "https://accounts.example.com",
            clientTokenProvider = { "client-token" },
            engine = MockEngine { request ->
                seen = request
                respond(
                    """{"source_account_id":"a1","destination_account_id":"a2","amount":"25.00","currency":"USD","debit_operation_id":"o1","credit_operation_id":"o2","source_available_balance":"75.00","destination_available_balance":"25.00"}""",
                    HttpStatusCode.Created,
                    json,
                )
            },
            correlationIdProvider = { "transfer-correlation" },
        )

        val transfer = client.createInternalTransfer(
            InternalTransferCreate("a1", "a2", "25.00", "transfer-key"),
        )

        assertEquals("25.00", transfer.amount)
        assertEquals("Bearer client-token", seen!!.headers[HttpHeaders.Authorization])
        assertEquals("transfer-correlation", seen!!.headers["X-Correlation-Id"])
        client.close()
    }

    @Test
    fun listOperationsEncodesRepeatedTypeFilters() = runTest {
        var seen: HttpRequestData? = null
        val client = AccountingApiClient(
            "https://accounts.example.com",
            clientTokenProvider = { "client-token" },
            engine = MockEngine { request ->
                seen = request
                respond(
                    """{"items":[{"operation_id":"op1","occurred_at":"2026-11-07T10:00:00Z","type":"CARD","direction":"DEBIT","amount":"12.50","currency":"USD","fx_rate":"2850.5","original_amount":"45000.00","original_currency":"CDF","balance_after":"137.50","merchant":{"name":"Kin Market","category":"5411","location":"Gombe, Kinshasa"},"description":null,"reference":"AUTH-1"}],"next_cursor":"next/cursor"}""",
                    HttpStatusCode.OK,
                    json,
                )
            },
        )

        val page = client.listOperations(
            OperationQuery(
                startDate = "2026-11-01",
                endDate = "2026-11-07",
                currency = CurrencyFilter.ALL,
                types = listOf(OperationType.CARD, OperationType.FX),
                merchant = "Kin Market",
                category = "5411",
                cursor = "previous/cursor",
                limit = 25,
            ),
        )

        assertEquals("Kin Market", page.items?.single()?.merchant?.name)
        assertEquals("5411", page.items?.single()?.merchant?.category)
        assertEquals("Gombe, Kinshasa", page.items?.single()?.merchant?.location)
        assertEquals("2850.5", page.items?.single()?.fxRate)
        assertEquals("next/cursor", page.nextCursor)
        val parameters = seen!!.url.parameters
        assertEquals(listOf("CARD", "FX"), parameters.getAll("type"))
        assertEquals("Kin Market", parameters["merchant"])
        assertEquals("5411", parameters["category"])
        assertEquals("previous/cursor", parameters["cursor"])
        assertEquals("25", parameters["limit"])
        client.close()
    }

    @Test
    fun createSubAccountSendsSavingsGoalAndParsesBalances() = runTest {
        var seen: HttpRequestData? = null
        val client = AccountingApiClient(
            "https://accounts.example.com",
            clientTokenProvider = { "client-token" },
            engine = MockEngine { request ->
                seen = request
                respond(
                    """{"id":"sub1","kind":"SUB_ACCOUNT","currency":"USD","name":"Rent","savings_goal":"Annual rent","target_amount":"500.00","ledger_balance":"40.00","held_balance":"0.00","available_balance":"40.00","created_at":"2026-11-07T10:00:00Z"}""",
                    HttpStatusCode.Created,
                    json,
                )
            },
        )

        val subAccount = client.createSubAccount(
            SubAccountCreate(
                name = "Rent",
                currency = AccountingCurrency.USD,
                savingsGoal = "Annual rent",
                targetAmount = "500.00",
                initialFunding = "40.00",
            ),
        )

        assertEquals("Rent", subAccount.name)
        assertEquals("Annual rent", subAccount.savingsGoal)
        assertEquals("40.00", subAccount.availableBalance)
        assertTrue((seen!!.body as TextContent).text.contains(""""savings_goal":"Annual rent""""))
        client.close()
    }

    @Test
    fun statementCreateSendsLanguageAndParsesWarnings() = runTest {
        var seen: HttpRequestData? = null
        val client = AccountingApiClient(
            "https://accounts.example.com",
            clientTokenProvider = { "client-token" },
            engine = MockEngine { request ->
                seen = request
                respond(
                    """{"statement_id":"s1","status":"PENDING","warnings":[{"field":"start_date","code":"STATEMENT_PERIOD_EXCEEDS_36_MONTHS","message":"Approved"}]}""",
                    HttpStatusCode.Accepted,
                    json,
                )
            },
            correlationIdProvider = { "statement-correlation" },
        )

        val accepted = client.createStatement(
            StatementCreate("2023-01-01", "2026-11-01", StatementFormat.CSV, StatementCurrency.ALL),
            acceptLanguage = "fr",
        )

        assertEquals("s1", accepted.statementId)
        assertEquals("STATEMENT_PERIOD_EXCEEDS_36_MONTHS", accepted.warnings?.single()?.code)
        assertEquals("fr", seen!!.headers[HttpHeaders.AcceptLanguage])
        assertEquals("statement-correlation", seen!!.headers["X-Correlation-Id"])
        client.close()
    }

    @Test
    fun downloadStatementReturnsBytesAndResponseMetadata() = runTest {
        val client = AccountingApiClient(
            "https://accounts.example.com",
            clientTokenProvider = { "client-token" },
            engine = MockEngine {
                respond(
                    content = "%PDF-demo".encodeToByteArray(),
                    status = HttpStatusCode.OK,
                    headers = headersOf(
                        HttpHeaders.ContentType to listOf("application/pdf"),
                        HttpHeaders.ContentDisposition to listOf("attachment; filename=statement.pdf"),
                        "Digest" to listOf("sha-256=abc"),
                    ),
                )
            },
        )

        val file = client.downloadStatement("statement-1")

        assertEquals("%PDF-demo", file.bytes.decodeToString())
        assertEquals("application/pdf", file.contentType)
        assertEquals("attachment; filename=statement.pdf", file.contentDisposition)
        assertEquals("sha-256=abc", file.digest)
        client.close()
    }

    @Test
    fun accountingErrorsPreserveApiCodeAndFields() = runTest {
        val client = AccountingApiClient(
            "https://accounts.example.com",
            clientTokenProvider = { "client-token" },
            engine = MockEngine {
                respond(
                    """{"error":{"code":"INVALID_CURRENCY","message":"Unsupported currency","fields":[{"field":"currency","code":"INVALID_CURRENCY"}],"severity":"BLOCKING"}}""",
                    HttpStatusCode.UnprocessableEntity,
                    json,
                )
            },
        )

        try {
            client.getAccounts()
            throw AssertionError("Expected AccountingApiException")
        } catch (error: AccountingApiException) {
            assertEquals(422, error.httpStatus)
            assertEquals("INVALID_CURRENCY", error.apiError?.code)
            assertEquals("currency", error.apiError?.fields?.single()?.field)
            assertEquals("Unsupported currency", error.message)
        } finally {
            client.close()
        }
    }

    @Test
    fun healthCheckDoesNotRequestAnAuthenticationToken() = runTest {
        var tokenRequested = false
        var seen: HttpRequestData? = null
        val client = AccountingApiClient(
            "https://accounts.example.com",
            clientTokenProvider = { tokenRequested = true; "client-token" },
            engine = MockEngine { request ->
                seen = request
                respond("""{"status":"ok"}""", HttpStatusCode.OK, json)
            },
        )

        assertEquals("ok", client.getHealth().status)
        assertFalse(tokenRequested)
        assertNull(seen!!.headers[HttpHeaders.Authorization])
        client.close()
    }

    @Test
    fun clientRequiresCredentialsForInternalCalls() = runTest {
        val client = AccountingApiClient(
            "https://accounts.example.com",
            clientTokenProvider = { "client-token" },
            engine = MockEngine { error("No request should be sent without internal credentials") },
        )

        try {
            client.getInternalCaller()
            throw AssertionError("Expected missing service credentials to fail")
        } catch (error: IllegalStateException) {
            assertTrue(error.message.orEmpty().contains("service token provider"))
        } finally {
            client.close()
        }
    }

    @Test
    fun remoteCleartextHttpIsRejected() {
        try {
            AccountingApiClient("http://accounts.example.com", { "token" }, devServiceName = "test")
            throw AssertionError("Expected cleartext remote URL to be rejected")
        } catch (expected: IllegalArgumentException) {
            assertNotNull(expected.message)
        }
    }
}
