package com.switsh.app.screens

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.switsh.app.R
import com.switsh.app.domains.accounting.AccountingApiException
import com.switsh.app.domains.accounting.AccountingCurrency
import com.switsh.app.domains.accounting.CurrencyFilter
import com.switsh.app.domains.accounting.OperationDirection
import com.switsh.app.domains.accounting.OperationLineView
import com.switsh.app.domains.accounting.OperationQuery
import com.switsh.app.domains.accounting.OperationType
import com.switsh.app.domains.accounting.StatementCreate
import com.switsh.app.domains.accounting.StatementCurrency
import com.switsh.app.domains.accounting.StatementDownload
import com.switsh.app.domains.accounting.StatementFormat
import com.switsh.app.domains.accounting.StatementStatus
import com.switsh.app.domains.accounting.SubAccountCreate
import com.switsh.app.model.Screen
import com.switsh.app.model.ScreenLabels
import com.switsh.app.ui.UiKit
import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.text.ParsePosition
import java.util.Calendar
import java.util.Locale
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.seconds

class BankingFragment : ScreenFragment() {
    private lateinit var ui: UiKit
    private lateinit var content: LinearLayout
    private lateinit var resultContainer: LinearLayout
    private lateinit var statusText: TextView
    private lateinit var dashboard: AccountsDashboard
    private var startDateField: EditText? = null
    private var endDateField: EditText? = null
    private var historyCurrency: Spinner? = null
    private var historyType: Spinner? = null
    private var historyMerchant: EditText? = null
    private var historyCategory: EditText? = null
    private var statementFormat: Spinner? = null
    private var statementCurrency: Spinner? = null
    private var statementLanguage: Spinner? = null
    private var statementStartDate: EditText? = null
    private var statementEndDate: EditText? = null
    private var latestStatementId: String? = null
    private var latestStatementFormat: StatementFormat? = null
    private var pendingDownload: StatementDownload? = null
    private var pendingDownloadTitle: String? = null
    private var pendingDownloadMime: String? = null
    private var historyRefreshJob: Job? = null
    private var statementPollJob: Job? = null
    private var historyNextCursor: String? = null
    private var historyLoadedCount = 0
    private var historyLoading = false
    private lateinit var historyLoadMoreButton: Button

    private val documentPicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data
        val file = pendingDownload
        pendingDownload = null
        if (result.resultCode != android.app.Activity.RESULT_OK || uri == null || file == null) return@registerForActivityResult
        try {
            requireContext().contentResolver.openOutputStream(uri)?.use { it.write(file.bytes) }
                ?: error("Unable to open the selected destination")
            message(label("bank.statement.downloaded"))
        } catch (_: Exception) {
            message(label("bank.statement.save_error"))
        }
    }

    override fun buildPage(screen: Screen): View {
        ui = UiKit(requireContext())
        val page = ui.vertical().apply { setBackgroundColor(ui.color(R.color.bg)) }
        ViewCompat.setOnApplyWindowInsetsListener(page) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.setPadding(0, bars.top, 0, bars.bottom)
            insets
        }
        val isHub = screenId == "bank-accounts"
        if (!isHub) page.addView(header(screen), ui.lp())
        val scroll = ScrollView(requireContext()).apply { clipToPadding = false }
        val side = if (isHub) 16 else 20
        content = ui.vertical().apply { setPadding(ui.dp(side), ui.dp(if (isHub) 20 else 16), ui.dp(side), ui.dp(24)) }
        scroll.addView(content, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        page.addView(scroll, ui.lp(height = 0, weight = 1f))
        page.addView(tabBar(screen.tab ?: "accounts"), ui.lp())

        when (screenId) {
            "bank-accounts" -> buildAccountsPage()
            "bank-subaccount" -> buildSubAccountPage()
            "bank-history" -> buildHistoryPage()
            "bank-statement" -> buildStatementPage()
            else -> addText(content, label("bank.screen.unavailable"), muted = true)
        }
        return page
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        when (screenId) {
            "bank-accounts" -> loadAccounts()
            "bank-subaccount" -> loadAvailableBalances()
            "bank-history" -> loadHistory()
        }
    }

    override fun onResume() {
        super.onResume()
        if (screenId == "bank-history") {
            historyRefreshJob?.cancel()
            historyRefreshJob = viewLifecycleOwner.lifecycleScope.launch {
                while (isActive) {
                    delay(30.seconds)
                    loadHistory()
                }
            }
        }
    }

    override fun onPause() {
        historyRefreshJob?.cancel()
        historyRefreshJob = null
        super.onPause()
    }

    private fun header(screen: Screen): View = ui.horizontal().apply {
        setBackgroundColor(ui.color(R.color.surface))
        setPadding(ui.dp(8), ui.dp(8), ui.dp(16), ui.dp(8))
        val back = ui.text("‹", 30f, R.color.text).apply {
            gravity = Gravity.CENTER
            setOnClickListener {
                if (parentFragmentManager.backStackEntryCount > 0) {
                    requireActivity().onBackPressedDispatcher.onBackPressed()
                }
            }
        }
        addView(back, ui.lp(width = ui.dp(44), height = ui.dp(44)))
        addView(ui.text(screen.title, 17f, bold = true), ui.lp(width = 0, weight = 1f))
    }

    private fun tabBar(activeId: String): View = ui.horizontal().apply {
        setBackgroundColor(ui.color(R.color.surface))
        setPadding(0, ui.dp(6), 0, ui.dp(6))
        TABS.forEach { tab ->
            val active = tab.id == activeId
            val tint = if (active) R.color.primary else R.color.text_faint
            val cell = ui.vertical().apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(0, ui.dp(4), 0, ui.dp(4))
                ui.ripple(this)
                setOnClickListener { navigate(tab.root) }
            }
            cell.addView(ui.icon(tab.icon, 24, tint), ui.lp(width = ui.dp(24), height = ui.dp(24), bottom = 2))
            val labelKey = when (tab.id) {
                "accounts" -> "bank.nav.accounts"
                "cards" -> "bank.nav.cards"
                "payments" -> "bank.nav.payments"
                "pfm" -> "bank.nav.budget"
                else -> "bank.nav.more"
            }
            cell.addView(ui.text(label(labelKey), 11f, tint, bold = active))
            addView(cell, ui.lp(width = 0, weight = 1f))
        }
    }

    private fun buildAccountsPage() {
        dashboard = AccountsDashboard(
            ui = ui,
            languageCode = navigator.appState.languageCode,
            customerName = navigator.appState.lastConnectedName,
            label = ::label,
            onRefresh = ::loadAccounts,
            onNavigate = ::navigate,
            onMessage = ::message,
        )
        content.addView(dashboard.view, ui.lp())
    }

    private fun buildSubAccountPage() {
        addText(content, label("bank.subaccount.title"), size = 20f, bold = true)
        addText(content, label("bank.subaccount.subtitle"), muted = true, bottom = 12)
        val balances = addText(content, label("bank.subaccount.loading"), muted = true, bottom = 12)
        statusText = balances
        val name = addInput(label("bank.subaccount.name"), label("bank.subaccount.name_hint"))
        addText(content, label("bank.subaccount.currency"), size = 13f, bold = true, top = 8, bottom = 4)
        val currency = addSpinner(listOf("USD", "CDF"))
        val goal = addInput(label("bank.subaccount.goal"), label("bank.subaccount.goal_hint"))
        val target = addInput(label("bank.subaccount.target"), "0.00", number = true)
        val funding = addInput(label("bank.subaccount.funding"), "0.00", number = true)
        content.addView(button(label("bank.subaccount.create")) {
            createSubAccount(name.text.toString(), currency.selectedItem.toString(), goal.text.toString(), target.text.toString(), funding.text.toString())
        }, ui.lp(top = 12))
        content.addView(button(label("bank.nav.back")) { navigate("bank-accounts") }, ui.lp(top = 8))
    }

    private fun buildHistoryPage() {
        addText(content, label("bank.history.title"), size = 20f, bold = true)
        addText(content, label("bank.history.subtitle"), muted = true, bottom = 12)
        val (defaultStart, defaultEnd) = defaultPeriod()
        startDateField = addInput(label("bank.history.start"), defaultStart)
        endDateField = addInput(label("bank.history.end"), defaultEnd)
        addText(content, label("bank.history.currency_label"), size = 13f, bold = true, top = 8, bottom = 4)
        historyCurrency = addSpinner(listOf(label("bank.history.currency_all"), "USD", "CDF"))
        addText(content, label("bank.history.type_label"), size = 13f, bold = true, top = 8, bottom = 4)
        historyType = addSpinner(
            listOf(
                label("bank.history.type_all"),
                label("bank.history.credit"),
                label("bank.history.debit"),
                label("bank.history.transfer"),
                label("bank.history.card"),
                label("bank.history.fx"),
            ),
        )
        historyMerchant = addInput(label("bank.history.merchant"), label("bank.history.merchant_hint"))
        historyCategory = addInput(label("bank.history.category"), label("bank.history.category_hint"))
        content.addView(button(label("bank.history.refresh")) { loadHistory() }, ui.lp(top = 10))
        statusText = addText(content, label("bank.history.loading"), muted = true, top = 8)
        resultContainer = ui.vertical()
        content.addView(resultContainer, ui.lp(top = 8))
        historyLoadMoreButton = button(label("bank.history.load_more")) { loadMoreHistory() }.apply {
            visibility = View.GONE
        }
        content.addView(historyLoadMoreButton, ui.lp(top = 8))
    }

    private fun buildStatementPage() {
        addText(content, label("bank.statement.title"), size = 20f, bold = true)
        addText(content, label("bank.statement.subtitle"), muted = true, bottom = 12)
        val (defaultStart, defaultEnd) = defaultPeriod()
        statementStartDate = addInput(label("bank.history.start"), defaultStart)
        statementEndDate = addInput(label("bank.history.end"), defaultEnd)
        addText(content, label("bank.subaccount.currency"), size = 13f, bold = true, top = 8, bottom = 4)
        statementCurrency = addSpinner(listOf(label("bank.history.currency_all"), "USD", "CDF"))
        addText(content, label("bank.statement.format"), size = 13f, bold = true, top = 8, bottom = 4)
        statementFormat = addSpinner(listOf("PDF", "CSV"))
        addText(content, label("bank.statement.language"), size = 13f, bold = true, top = 8, bottom = 4)
        statementLanguage = addSpinner(
            listOf(
                label("bank.language.fr"),
                label("bank.language.en"),
                label("bank.language.ln"),
                label("bank.language.sw"),
            ),
        ).apply {
            setSelection(
                when (navigator.appState.languageCode) {
                    "en" -> 1
                    "ln" -> 2
                    "sw" -> 3
                    else -> 0
                },
            )
        }
        statusText = addText(content, "", muted = true, top = 8)
        content.addView(button(label("bank.statement.create")) { createStatement() }, ui.lp(top = 10))
        content.addView(button(label("bank.statement.check_download")) { checkStatement() }, ui.lp(top = 8))
    }

    private fun loadAccounts() {
        dashboard.showStatus(label("bank.accounts.loading"))
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val overview = withContext(Dispatchers.IO) {
                    navigator.accountingApi.getAccounts(AccountingCurrency.USD)
                }
                dashboard.render(overview)
                dashboard.showStatus(label("bank.accounts.loaded"))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                dashboard.showStatus(apiError(error, "bank.accounts.load_error"))
            }
        }
    }

    private fun loadAvailableBalances() {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val overview = withContext(Dispatchers.IO) { navigator.accountingApi.getAccounts() }
                statusText.text = overview.wallets.orEmpty()
                    .joinToString(" · ") { "${it.currency?.name ?: "—"} ${label("bank.subaccount.available")} : ${it.availableBalance ?: "—"}" }
                    .ifBlank { label("bank.subaccount.balance_error") }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                statusText.text = apiError(error, "bank.subaccount.loading_error")
            }
        }
    }

    private fun createSubAccount(name: String, currencyValue: String, goal: String, targetValue: String, fundingValue: String) {
        val normalizedName = name.trim()
        if (normalizedName.codePointCount(0, normalizedName.length) !in 3..50) {
            message(label("bank.subaccount.name_error"))
            return
        }
        val target = parseOptionalAmount(targetValue, positiveOnly = true)
        if (targetValue.isNotBlank() && target == null) return
        val funding = parseOptionalAmount(fundingValue, positiveOnly = false)
        if (fundingValue.isNotBlank() && funding == null) return
        viewLifecycleOwner.lifecycleScope.launch {
            statusText.text = label("bank.subaccount.creating")
            try {
                withContext(Dispatchers.IO) {
                    navigator.accountingApi.createSubAccount(
                        SubAccountCreate(
                            name = normalizedName,
                            currency = AccountingCurrency.valueOf(currencyValue),
                            savingsGoal = goal.trim().takeIf(String::isNotEmpty),
                            targetAmount = target,
                            initialFunding = funding,
                        ),
                    )
                }
                message(label("bank.subaccount.created"))
                navigator.reset("bank-accounts")
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                statusText.text = apiError(error, "bank.subaccount.create_error")
            }
        }
    }

    private fun parseOptionalAmount(value: String, positiveOnly: Boolean): String? {
        val raw = value.trim()
        if (raw.isEmpty()) return null
        val amount = raw.toBigDecimalOrNull()
        if (amount == null || (positiveOnly && amount <= BigDecimal.ZERO) || (!positiveOnly && amount < BigDecimal.ZERO)) {
            message(label(if (positiveOnly) "bank.subaccount.amount_error" else "bank.subaccount.funding_error"))
            return null
        }
        return amount.toPlainString()
    }

    private fun loadHistory() = loadHistory(cursor = null, append = false)

    private fun loadMoreHistory() {
        val cursor = historyNextCursor ?: return
        loadHistory(cursor = cursor, append = true)
    }

    private fun loadHistory(cursor: String?, append: Boolean) {
        if (historyLoading) return
        if (append && cursor == null) return
        val start = startDateField?.text?.toString()?.trim().orEmpty()
        val end = endDateField?.text?.toString()?.trim().orEmpty()
        if (!isIsoDate(start) || !isIsoDate(end) || end < start) {
            statusText.text = label("bank.history.date_error")
            return
        }
        val currency = when (historyCurrency?.selectedItemPosition) {
            1 -> CurrencyFilter.USD
            2 -> CurrencyFilter.CDF
            else -> CurrencyFilter.ALL
        }
        val types = when (historyType?.selectedItemPosition) {
            1 -> listOf(OperationType.CREDIT)
            2 -> listOf(OperationType.DEBIT)
            3 -> listOf(OperationType.TRANSFER)
            4 -> listOf(OperationType.CARD)
            5 -> listOf(OperationType.FX)
            else -> emptyList()
        }
        val merchant = historyMerchant?.text?.toString()?.trim()?.takeIf(String::isNotEmpty)
        val category = historyCategory?.text?.toString()?.trim()?.takeIf(String::isNotEmpty)
        historyLoading = true
        historyLoadMoreButton.isEnabled = false
        if (!append) {
            historyLoadedCount = 0
            historyNextCursor = null
            historyLoadMoreButton.visibility = View.GONE
            resultContainer.removeAllViews()
            statusText.text = label("bank.history.loading")
        } else {
            statusText.text = label("bank.history.loading_more")
        }
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val page = withContext(Dispatchers.IO) {
                    navigator.accountingApi.listOperations(
                        OperationQuery(
                            startDate = start,
                            endDate = end,
                            currency = currency,
                            types = types,
                            merchant = merchant,
                            category = category,
                            cursor = cursor,
                            limit = 100,
                        ),
                    )
                }
                val operations = page.items.orEmpty()
                if (!append && operations.isEmpty()) addText(resultContainer, label("bank.history.none"), muted = true)
                else operations.forEach { addOperation(resultContainer, it) }
                historyLoadedCount += operations.size
                historyNextCursor = page.nextCursor
                historyLoadMoreButton.visibility = if (historyNextCursor == null) View.GONE else View.VISIBLE
                statusText.text = buildString {
                    append(String.format(Locale.ROOT, label("bank.history.count"), historyLoadedCount))
                    if (page.nextCursor != null) append(label("bank.history.more"))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                statusText.text = apiError(error, "bank.history.load_error")
            } finally {
                historyLoading = false
                historyLoadMoreButton.isEnabled = true
            }
        }
    }

    private fun addOperation(parent: LinearLayout, operation: OperationLineView) {
        val currency = operation.currency?.name ?: "—"
        val amount = operation.amount ?: "—"
        val sign = if (operation.direction == OperationDirection.CREDIT) "+" else "−"
        val merchant = operation.merchant
        val title = merchant?.name?.takeIf(String::isNotBlank)
            ?: operation.description?.takeIf(String::isNotBlank)
            ?: operation.type?.name
            ?: label("bank.history.transaction")
        val details = buildList {
            operation.occurredAt?.let(::add)
            merchant?.category?.takeIf(String::isNotBlank)?.let { add(it) }
            merchant?.location?.takeIf(String::isNotBlank)?.let { add(it) }
            if (operation.originalAmount != null && operation.originalCurrency != null) {
                add("${label("bank.history.origin")} : ${operation.originalAmount} ${operation.originalCurrency}")
            }
            operation.fxRate?.let { add("${label("bank.history.rate")} : $it") }
            operation.balanceAfter?.let { add("${label("bank.history.balance_after")} : $it $currency") }
        }.joinToString(" · ").ifBlank { label("bank.history.details_unavailable") }
        val card = ui.vertical().apply {
            background = ui.rounded(R.color.surface, 12, R.color.border)
            setPadding(ui.dp(14), ui.dp(12), ui.dp(14), ui.dp(12))
        }
        addText(card, "$title · $sign $amount $currency", bold = true)
        addText(card, details, size = 12f, muted = true, top = 4)
        parent.addView(card, ui.lp(top = 6))
    }

    private fun createStatement() {
        val start = statementStartDate?.text?.toString()?.trim().orEmpty()
        val end = statementEndDate?.text?.toString()?.trim().orEmpty()
        if (!isIsoDate(start) || !isIsoDate(end) || end < start) {
            statusText.text = label("bank.history.date_error")
            return
        }
        if (!withinStatementWindow(start)) {
            statusText.text = label("bank.statement.period_error")
            return
        }
        val format = if (statementFormat?.selectedItemPosition == 1) StatementFormat.CSV else StatementFormat.PDF
        val currency = when (statementCurrency?.selectedItemPosition) {
            1 -> StatementCurrency.USD
            2 -> StatementCurrency.CDF
            else -> StatementCurrency.ALL
        }
        val language = when (statementLanguage?.selectedItemPosition) {
            1 -> "en"
            2 -> "ln"
            3 -> "sw"
            else -> "fr"
        }
        statusText.text = label("bank.statement.creating")
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val accepted = withContext(Dispatchers.IO) {
                    navigator.accountingApi.createStatement(
                        StatementCreate(start, end, format, currency, language),
                        acceptLanguage = language,
                    )
                }
                val id = accepted.statementId
                if (id.isNullOrBlank()) {
                    statusText.text = label("bank.statement.missing_id")
                    return@launch
                }
                latestStatementId = id
                latestStatementFormat = format
                val warnings = accepted.warnings.orEmpty().mapNotNull { it.message }.joinToString("\n")
                statusText.text = buildString {
                    append(String.format(Locale.ROOT, label("bank.statement.status"), id, statementStatusLabel(accepted.status ?: StatementStatus.PENDING)))
                    if (warnings.isNotBlank()) append("\n$warnings")
                }
                checkStatement()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                statusText.text = apiError(error, "bank.statement.create_error")
            }
        }
    }

    private fun checkStatement() {
        val id = latestStatementId
        if (id.isNullOrBlank()) {
            statusText.text = label("bank.statement.create_first")
            return
        }
        statementPollJob?.cancel()
        statementPollJob = viewLifecycleOwner.lifecycleScope.launch {
            try {
                repeat(STATEMENT_POLL_ATTEMPTS) { attempt ->
                    statusText.text = label("bank.statement.checking")
                    val statement = withContext(Dispatchers.IO) { navigator.accountingApi.getStatement(id) }
                    when (statement.status) {
                        StatementStatus.READY -> {
                            downloadStatement(id, statement.format ?: latestStatementFormat ?: StatementFormat.PDF)
                            return@launch
                        }
                        StatementStatus.FAILED -> {
                            statusText.text = label("bank.statement.failed")
                            return@launch
                        }
                        else -> {
                            if (attempt == STATEMENT_POLL_ATTEMPTS - 1) {
                                statusText.text = label("bank.statement.pending")
                            } else {
                                delay(STATEMENT_POLL_INTERVAL)
                            }
                        }
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                statusText.text = apiError(error, "bank.statement.check_error")
            }
        }
    }

    private fun downloadStatement(id: String, format: StatementFormat) {
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                val file = withContext(Dispatchers.IO) { navigator.accountingApi.downloadStatement(id) }
                pendingDownload = file
                pendingDownloadTitle = "switsh-statement-${id.take(8)}.${format.name.lowercase(Locale.ROOT)}"
                pendingDownloadMime = if (format == StatementFormat.PDF) "application/pdf" else "text/csv"
                statusText.text = label("bank.statement.save_location")
                val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = pendingDownloadMime
                    putExtra(Intent.EXTRA_TITLE, pendingDownloadTitle)
                }
                documentPicker.launch(intent)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                statusText.text = apiError(error, "bank.statement.download_error")
            }
        }
    }

    private fun addInput(label: String, hint: String, number: Boolean = false): EditText {
        addText(content, label, size = 13f, bold = true, top = 8, bottom = 4)
        return EditText(requireContext()).apply {
            setSingleLine(true)
            textSize = 14f
            setTextColor(ui.color(R.color.text))
            setHintTextColor(ui.color(R.color.text_faint))
            this.hint = hint
            inputType = if (number) android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL else android.text.InputType.TYPE_CLASS_TEXT
            background = ui.rounded(R.color.surface, 8, R.color.border)
            setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10))
        }.also { content.addView(it, ui.lp()) }
    }

    private fun addSpinner(items: List<String>): Spinner = Spinner(requireContext()).apply {
        adapter = ArrayAdapter(requireContext(), android.R.layout.simple_spinner_dropdown_item, items)
        background = ui.rounded(R.color.surface, 8, R.color.border)
    }.also { content.addView(it, ui.lp(top = 8)) }

    private fun addText(
        parent: LinearLayout,
        value: CharSequence,
        size: Float = 14f,
        bold: Boolean = false,
        muted: Boolean = false,
        top: Int = 0,
        bottom: Int = 0,
    ): TextView = ui.text(value, size, if (muted) R.color.text_muted else R.color.text, bold).also {
        parent.addView(it, ui.lp(top = top, bottom = bottom))
    }

    private fun button(label: String, action: () -> Unit): Button =
        Button(requireContext()).apply {
            text = label
            isAllCaps = false
            setTextColor(ui.color(R.color.primary))
            backgroundTintList = android.content.res.ColorStateList.valueOf(ui.color(R.color.primary_highlight))
            setOnClickListener { action() }
        }

    private fun defaultPeriod(): Pair<String, String> {
        val today = Calendar.getInstance()
        val end = dateFormat().format(today.time)
        today.set(Calendar.DAY_OF_MONTH, 1)
        return dateFormat().format(today.time) to end
    }

    private fun dateFormat() = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)

    private fun isIsoDate(value: String): Boolean {
        val parser = dateFormat().apply { isLenient = false }
        val position = ParsePosition(0)
        return parser.parse(value, position) != null && position.index == value.length
    }

    private fun withinStatementWindow(startDate: String): Boolean {
        val start = dateFormat().apply { isLenient = false }.parse(startDate) ?: return false
        val oldestAllowed = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.MONTH, -36)
        }.time
        return !start.before(oldestAllowed)
    }

    private fun apiError(error: Exception, fallback: String): String =
        if (error is AccountingApiException) {
            val code = error.apiError?.code
            val detail = error.apiError?.message ?: error.message
            listOfNotNull(label(fallback), code, detail).joinToString(" ")
        } else {
            label(fallback)
        }

    private fun statementStatusLabel(status: StatementStatus): String = label(
        when (status) {
            StatementStatus.PENDING -> "bank.statement.status.pending"
            StatementStatus.READY -> "bank.statement.status.ready"
            StatementStatus.FAILED -> "bank.statement.status.failed"
        },
    )

    private fun label(key: String): String =
        ScreenLabels.resolve("{{$key}}", navigator.appState.languageCode).orEmpty()

    private companion object {
        const val STATEMENT_POLL_ATTEMPTS = 15
        val STATEMENT_POLL_INTERVAL = 2.seconds
    }
}
