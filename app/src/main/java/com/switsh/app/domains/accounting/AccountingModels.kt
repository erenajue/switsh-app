package com.switsh.app.domains.accounting

import com.google.gson.annotations.SerializedName

enum class AccountingCurrency { USD, CDF }
enum class CurrencyFilter { ALL, USD, CDF }
enum class AccountKind { WALLET, SUB_ACCOUNT }
enum class OperationType { CREDIT, DEBIT, TRANSFER, CARD, FX }
enum class OperationDirection { CREDIT, DEBIT }
enum class AccountingTier { TIER_1, TIER_2, TIER_3 }
enum class StatementFormat { PDF, CSV }
enum class StatementCurrency { USD, CDF, ALL }
enum class StatementStatus { PENDING, READY, FAILED }

data class HealthView(val status: String? = null)

data class InternalCallerView(
    val service: String? = null,
    @SerializedName("dev_auth") val devAuth: Boolean? = null,
)

data class OpenAccountRequest(
    @SerializedName("customer_id") val customerId: String,
    @SerializedName("client_number") val clientNumber: String,
    @SerializedName("full_name") val fullName: String,
    val tier: AccountingTier,
    val address: String? = null,
    @SerializedName("app_language") val appLanguage: String? = null,
    @SerializedName("reference_currency") val referenceCurrency: AccountingCurrency? = null,
    @SerializedName("source_event_id") val sourceEventId: String? = null,
)

data class OpenedAccountView(
    @SerializedName("profile_id") val profileId: String? = null,
    val wallets: List<OpenedWalletView>? = null,
)

data class OpenedWalletView(
    val id: String? = null,
    val currency: AccountingCurrency? = null,
    val label: String? = null,
    val iban: String? = null,
)

data class BalancesView(
    @SerializedName("ledger_balance") val ledgerBalance: String? = null,
    @SerializedName("held_balance") val heldBalance: String? = null,
    @SerializedName("available_balance") val availableBalance: String? = null,
)

data class WalletView(
    val id: String? = null,
    val kind: AccountKind? = null,
    val currency: AccountingCurrency? = null,
    val label: String? = null,
    val iban: String? = null,
    @SerializedName("ledger_balance") val ledgerBalance: String? = null,
    @SerializedName("held_balance") val heldBalance: String? = null,
    @SerializedName("available_balance") val availableBalance: String? = null,
)

data class SubAccountView(
    val id: String? = null,
    val kind: AccountKind? = null,
    val currency: AccountingCurrency? = null,
    val name: String? = null,
    @SerializedName("savings_goal") val savingsGoal: String? = null,
    @SerializedName("target_amount") val targetAmount: String? = null,
    @SerializedName("ledger_balance") val ledgerBalance: String? = null,
    @SerializedName("held_balance") val heldBalance: String? = null,
    @SerializedName("available_balance") val availableBalance: String? = null,
    @SerializedName("created_at") val createdAt: String? = null,
)

data class SubAccountListView(val items: List<SubAccountView>? = null)

data class AccountsOverviewView(
    @SerializedName("profile_id") val profileId: String? = null,
    val wallets: List<WalletView>? = null,
    @SerializedName("sub_accounts") val subAccounts: List<SubAccountView>? = null,
    @SerializedName("reference_currency") val referenceCurrency: AccountingCurrency? = null,
    @SerializedName("consolidated_total") val consolidatedTotal: String? = null,
    @SerializedName("fx_rate") val fxRate: String? = null,
    @SerializedName("fx_rate_date") val fxRateDate: String? = null,
)

data class WalletLabelUpdate(
    // Null is meaningful: the API resets the label to the currency's default name.
    val label: String?,
)

data class SubAccountCreate(
    val name: String,
    val currency: AccountingCurrency,
    @SerializedName("savings_goal") val savingsGoal: String? = null,
    @SerializedName("target_amount") val targetAmount: String? = null,
    @SerializedName("initial_funding") val initialFunding: String? = null,
)

data class InternalTransferCreate(
    @SerializedName("source_account_id") val sourceAccountId: String,
    @SerializedName("destination_account_id") val destinationAccountId: String,
    val amount: String,
    @SerializedName("idempotency_key") val idempotencyKey: String,
)

data class InternalTransferView(
    @SerializedName("source_account_id") val sourceAccountId: String? = null,
    @SerializedName("destination_account_id") val destinationAccountId: String? = null,
    val amount: String? = null,
    val currency: AccountingCurrency? = null,
    @SerializedName("debit_operation_id") val debitOperationId: String? = null,
    @SerializedName("credit_operation_id") val creditOperationId: String? = null,
    @SerializedName("source_available_balance") val sourceAvailableBalance: String? = null,
    @SerializedName("destination_available_balance") val destinationAvailableBalance: String? = null,
)

data class OperationQuery(
    @SerializedName("start_date") val startDate: String,
    @SerializedName("end_date") val endDate: String,
    val currency: CurrencyFilter? = null,
    val types: List<OperationType> = emptyList(),
    val merchant: String? = null,
    val category: String? = null,
    val cursor: String? = null,
    val limit: Int? = null,
)

data class MerchantView(
    val name: String? = null,
    val category: String? = null,
    val location: String? = null,
)

data class OperationLineView(
    @SerializedName("operation_id") val operationId: String? = null,
    @SerializedName("occurred_at") val occurredAt: String? = null,
    @SerializedName("account_id") val accountId: String? = null,
    @SerializedName("account_kind") val accountKind: AccountKind? = null,
    val type: OperationType? = null,
    val direction: OperationDirection? = null,
    val amount: String? = null,
    val currency: AccountingCurrency? = null,
    @SerializedName("fx_rate") val fxRate: String? = null,
    @SerializedName("original_amount") val originalAmount: String? = null,
    @SerializedName("original_currency") val originalCurrency: AccountingCurrency? = null,
    @SerializedName("balance_after") val balanceAfter: String? = null,
    val merchant: MerchantView? = null,
    val description: String? = null,
    val reference: String? = null,
)

data class OperationPageView(
    val items: List<OperationLineView>? = null,
    @SerializedName("next_cursor") val nextCursor: String? = null,
)

data class StatementCreate(
    @SerializedName("start_date") val startDate: String,
    @SerializedName("end_date") val endDate: String,
    val format: StatementFormat,
    val currency: StatementCurrency,
    val language: String? = null,
    @SerializedName("compliance_approval_id") val complianceApprovalId: String? = null,
)

data class WarningView(
    val field: String? = null,
    val code: String? = null,
    val message: String? = null,
)

data class StatementAcceptedView(
    @SerializedName("statement_id") val statementId: String? = null,
    val status: StatementStatus? = null,
    val warnings: List<WarningView>? = null,
)

data class StatementView(
    @SerializedName("statement_id") val statementId: String? = null,
    val status: StatementStatus? = null,
    @SerializedName("start_date") val startDate: String? = null,
    @SerializedName("end_date") val endDate: String? = null,
    val format: StatementFormat? = null,
    val currency: StatementCurrency? = null,
    val language: String? = null,
    @SerializedName("compliance_approval_id") val complianceApprovalId: String? = null,
    @SerializedName("download_url") val downloadUrl: String? = null,
    val sha256: String? = null,
    @SerializedName("created_at") val createdAt: String? = null,
    @SerializedName("completed_at") val completedAt: String? = null,
)

data class StatementDownload(
    val bytes: ByteArray,
    val contentType: String?,
    val contentDisposition: String?,
    val digest: String?,
)

data class AccountingFieldError(
    val field: String? = null,
    val code: String? = null,
    val message: String? = null,
)

data class AccountingApiError(
    val code: String? = null,
    val message: String? = null,
    val fields: List<AccountingFieldError>? = null,
    val severity: String? = null,
)

data class AccountingErrorBody(val error: AccountingApiError? = null)
