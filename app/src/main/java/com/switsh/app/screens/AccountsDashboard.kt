package com.switsh.app.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.widget.ImageViewCompat
import com.switsh.app.R
import com.switsh.app.domains.accounting.AccountDisplayFormatter
import com.switsh.app.domains.accounting.AccountingCurrency
import com.switsh.app.domains.accounting.AccountsOverviewView
import com.switsh.app.domains.accounting.SubAccountView
import com.switsh.app.domains.accounting.WalletView
import com.switsh.app.ui.UiKit

/**
 * "Mes comptes" hub: consolidated balance, a currency filter, one card per wallet with its
 * sub-accounts nested inside, and the entry points to sub-account creation, history and statements.
 */
class AccountsDashboard(
    private val ui: UiKit,
    private val languageCode: String,
    customerName: String?,
    private val label: (String) -> String,
    private val onRefresh: () -> Unit,
    private val onNavigate: (String) -> Unit,
    private val onMessage: (String) -> Unit,
) {
    val view: LinearLayout = ui.vertical()

    private lateinit var heroTitle: TextView
    private lateinit var heroAmount: TextView
    private lateinit var heroRate: TextView
    private lateinit var heroChips: LinearLayout
    private lateinit var walletCountChip: TextView
    private lateinit var subAccountCountChip: TextView
    private lateinit var statusText: TextView
    private val filterOptions = mutableListOf<Pair<AccountingCurrency?, TextView>>()
    private val accountsContainer: LinearLayout = ui.vertical()
    private var overview: AccountsOverviewView? = null
    private var filter: AccountingCurrency? = null

    init {
        view.addView(greeting(customerName), ui.lp())
        view.addView(hero(), ui.lp(top = 16))
        view.addView(statusRow(), ui.lp(top = 4))
        view.addView(filterControl(), ui.lp(top = 4))
        view.addView(accountsContainer, ui.lp())
        view.addView(
            actionButton("plus", label("bank.accounts.subaccounts"), dashed = true) { onNavigate("bank-subaccount") },
            ui.lp(top = 16),
        )
        view.addView(
            actionButton("file", label("bank.accounts.history"), dashed = false) { onNavigate("bank-history") },
            ui.lp(top = 8),
        )
        view.addView(
            actionButton("download", label("bank.accounts.statement"), dashed = false) { onNavigate("bank-statement") },
            ui.lp(top = 8),
        )
        render(null)
    }

    fun showStatus(text: String) {
        statusText.text = text
    }

    fun render(data: AccountsOverviewView?) {
        overview = data
        renderHero()
        renderAccounts()
    }

    private fun greeting(name: String?): View = ui.vertical().apply {
        val displayName = name?.trim()?.takeIf(String::isNotEmpty)
        if (displayName == null) {
            addView(ui.text(label("bank.accounts.greeting"), 19f, bold = true))
        } else {
            addView(ui.text(label("bank.accounts.greeting"), 12f, R.color.text_muted))
            addView(ui.text(displayName, 19f, bold = true), ui.lp(top = 2))
        }
    }

    private fun hero(): View = ui.vertical().apply {
        background = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(ui.color(R.color.primary), ui.color(R.color.primary_active)),
        ).apply { cornerRadius = ui.dpf(24f) }
        setPadding(ui.dp(20), ui.dp(20), ui.dp(20), ui.dp(20))
        heroTitle = ui.text("", 11f, R.color.on_primary_muted, bold = true).apply {
            isAllCaps = true
            letterSpacing = 0.06f
        }
        addView(heroTitle)
        heroAmount = ui.text("—", 32f, R.color.white, bold = true)
        addView(heroAmount, ui.lp(top = 6))
        heroRate = ui.text("", 12f, R.color.on_primary_muted)
        addView(heroRate, ui.lp(top = 4))
        heroChips = ui.horizontal()
        walletCountChip = heroChip()
        subAccountCountChip = heroChip()
        heroChips.addView(walletCountChip, ui.lp(width = WRAP))
        heroChips.addView(subAccountCountChip, ui.lp(width = WRAP, start = 8))
        addView(heroChips, ui.lp(top = 12))
    }

    private fun heroChip(): TextView = ui.text("", 12f, R.color.white, bold = true).apply {
        background = GradientDrawable().apply {
            cornerRadius = ui.dpf(999f)
            setColor(HERO_CHIP_FILL)
        }
        setPadding(ui.dp(10), ui.dp(6), ui.dp(10), ui.dp(6))
    }

    private fun statusRow(): View = ui.horizontal().apply {
        statusText = ui.text("", 12f, R.color.text_muted)
        addView(statusText, ui.lp(width = 0, weight = 1f))
        val refresh = ui.text(label("bank.accounts.refresh"), 13f, R.color.primary, bold = true).apply {
            gravity = Gravity.CENTER
            minHeight = ui.dp(44)
            setPadding(ui.dp(12), 0, ui.dp(4), 0)
            ui.ripple(this)
            setOnClickListener { onRefresh() }
        }
        addView(refresh, ui.lp(width = WRAP))
    }

    private fun filterControl(): View = ui.horizontal().apply {
        background = ui.rounded(R.color.surface_offset2, 999)
        setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4))
        listOf(
            null to label("bank.accounts.filter_all"),
            AccountingCurrency.USD to AccountingCurrency.USD.name,
            AccountingCurrency.CDF to AccountingCurrency.CDF.name,
        ).forEach { (currency, text) ->
            val option = ui.text(text, 13f, R.color.text_muted, bold = true).apply {
                gravity = Gravity.CENTER
                minHeight = ui.dp(44)
                setOnClickListener {
                    filter = currency
                    renderAccounts()
                }
            }
            filterOptions += currency to option
            addView(option, ui.lp(width = 0, weight = 1f))
        }
    }

    private fun updateFilterOptions() {
        filterOptions.forEach { (currency, option) ->
            val active = currency == filter
            option.isSelected = active
            option.background = if (active) ui.rounded(R.color.surface, 999) else null
            option.setTextColor(ui.color(if (active) R.color.text else R.color.text_muted))
        }
    }

    private fun renderHero() {
        val data = overview
        val reference = data?.referenceCurrency
        heroTitle.text = listOfNotNull(label("bank.accounts.total"), reference?.let { "(${it.name})" }).joinToString(" ")
        heroAmount.text = when {
            data == null -> "—"
            else -> AccountDisplayFormatter.money(data.consolidatedTotal, reference, languageCode)
                ?: label("bank.accounts.unavailable")
        }
        val rate = AccountDisplayFormatter.rate(data?.fxRate, languageCode)
        heroRate.visibility = if (rate == null) View.GONE else View.VISIBLE
        heroRate.text = rate?.let {
            val date = AccountDisplayFormatter.date(data?.fxRateDate, languageCode) ?: label("bank.accounts.rate_date_missing")
            "${label("bank.accounts.fx_rate")} : 1 USD = $it CDF · $date"
        }.orEmpty()
        heroChips.visibility = if (data == null) View.GONE else View.VISIBLE
        walletCountChip.text = "${label("bank.nav.accounts")} · ${data?.wallets.orEmpty().size}"
        subAccountCountChip.text = "${label("bank.accounts.subaccounts_short")} · ${data?.subAccounts.orEmpty().size}"
    }

    private fun renderAccounts() {
        updateFilterOptions()
        accountsContainer.removeAllViews()
        val data = overview ?: return
        val wallets = data.wallets.orEmpty()
        val subAccounts = data.subAccounts.orEmpty()
        listOf(AccountingCurrency.USD, AccountingCurrency.CDF)
            .filter { filter == null || it == filter }
            .forEach { currency ->
                val wallet = wallets.firstOrNull { it.currency == currency }
                accountsContainer.addView(
                    walletCard(currency, wallet, subAccounts.filter { it.currency == currency }),
                    ui.lp(top = 12),
                )
            }
        val withoutCurrency = subAccounts.filter { it.currency == null }
        if (filter == null && withoutCurrency.isNotEmpty()) {
            val card = card()
            card.addView(sectionLabel(label("bank.accounts.subaccounts_title")), ui.lp(bottom = 4))
            withoutCurrency.forEach { addSubAccountRow(card, it) }
            accountsContainer.addView(card, ui.lp(top = 12))
        }
    }

    private fun walletCard(currency: AccountingCurrency, wallet: WalletView?, subAccounts: List<SubAccountView>): View = card().apply {
        val top = ui.horizontal(centered = false)
        val identity = ui.vertical()
        val titleRow = ui.horizontal()
        titleRow.addView(currencyBadge(currency), ui.lp(width = WRAP))
        val title = wallet?.label?.takeIf(String::isNotBlank) ?: "${label("bank.accounts.wallet")} ${currency.name}"
        titleRow.addView(ui.text(title, 16f, bold = true), ui.lp(width = 0, weight = 1f, start = 8))
        identity.addView(titleRow)
        val iban = wallet?.iban?.takeIf(String::isNotBlank)
        val identifier = when {
            wallet == null -> label("bank.accounts.wallet_missing")
            iban == null -> "${label("bank.accounts.local_id")} : ${label("bank.accounts.unavailable")}"
            else -> iban
        }
        identity.addView(ui.text(identifier, 12f, R.color.text_muted), ui.lp(top = 4))
        top.addView(identity, ui.lp(width = 0, weight = 1f))
        if (iban != null) top.addView(copyButton(iban, currency), ui.lp(width = ui.dp(44), height = ui.dp(44), start = 8))
        addView(top)

        if (wallet != null) {
            addView(ui.text(label("bank.accounts.available_balance"), 12f, R.color.text_muted), ui.lp(top = 12))
            addView(ui.text(money(wallet.availableBalance, currency), 26f, bold = true), ui.lp(top = 2))
            val tiles = ui.horizontal(centered = false)
            tiles.addView(balanceTile(label("bank.accounts.ledger_balance"), money(wallet.ledgerBalance, currency)), ui.lp(width = 0, weight = 1f, end = 4))
            tiles.addView(balanceTile(label("bank.accounts.held_balance"), money(wallet.heldBalance, currency)), ui.lp(width = 0, weight = 1f, start = 4))
            addView(tiles, ui.lp(top = 12))
        }
        if (wallet != null || subAccounts.isNotEmpty()) addSubAccountSection(this, currency, subAccounts)
    }

    private fun addSubAccountSection(card: LinearLayout, currency: AccountingCurrency, subAccounts: List<SubAccountView>) {
        val header = ui.horizontal()
        header.addView(
            sectionLabel("${label("bank.accounts.subaccounts_short")} ${currency.name} · ${subAccounts.size}"),
            ui.lp(width = 0, weight = 1f),
        )
        if (subAccounts.isNotEmpty()) {
            val subtotal = AccountDisplayFormatter.sum(subAccounts.map { it.availableBalance })
            header.addView(ui.text(money(subtotal, currency), 12f, R.color.text_muted, bold = true), ui.lp(width = WRAP, start = 8))
        }
        card.addView(header, ui.lp(top = 16, bottom = 4))
        if (subAccounts.isEmpty()) {
            card.addView(ui.text(label("bank.accounts.no_subaccounts"), 13f, R.color.text_muted), ui.lp(top = 4))
        } else {
            subAccounts.forEach { addSubAccountRow(card, it) }
        }
    }

    private fun addSubAccountRow(card: LinearLayout, account: SubAccountView) {
        card.addView(View(ui.ctx).apply { setBackgroundColor(ui.color(R.color.divider)) }, ui.lp(height = ui.dp(1)))
        val row = ui.horizontal().apply { setPadding(0, ui.dp(12), 0, ui.dp(12)) }
        val iconBox = FrameLayout(ui.ctx).apply { background = ui.rounded(R.color.accent_highlight, 12) }
        iconBox.addView(ui.icon("piggy", 20, R.color.accent_hover), FrameLayout.LayoutParams(ui.dp(20), ui.dp(20), Gravity.CENTER))
        row.addView(iconBox, ui.lp(width = ui.dp(40), height = ui.dp(40)))

        val body = ui.vertical()
        val titleRow = ui.horizontal()
        val name = account.name?.takeIf(String::isNotBlank) ?: label("bank.subaccount.default_name")
        titleRow.addView(ui.text(name, 14f, bold = true), ui.lp(width = 0, weight = 1f))
        titleRow.addView(ui.text(money(account.availableBalance, account.currency), 14f, bold = true), ui.lp(width = WRAP, start = 8))
        body.addView(titleRow)
        val percent = AccountDisplayFormatter.progressPercent(account.availableBalance, account.targetAmount)
        if (percent != null) body.addView(progressBar(percent, account.currency), ui.lp(height = ui.dp(6), top = 6))
        val details = buildList {
            account.targetAmount?.let { add("${label("bank.accounts.target")} ${money(it, account.currency)}") }
            percent?.let { add("$it %") }
            account.savingsGoal?.takeIf(String::isNotBlank)?.let(::add)
        }.joinToString(" · ")
        if (details.isNotEmpty()) body.addView(ui.text(details, 11f, R.color.text_muted), ui.lp(top = 6))
        row.addView(body, ui.lp(width = 0, weight = 1f, start = 12))
        card.addView(row, ui.lp())
    }

    private fun progressBar(percent: Int, currency: AccountingCurrency?): View = ui.horizontal().apply {
        weightSum = 100f
        background = ui.rounded(R.color.surface_offset2, 999)
        contentDescription = "$percent %"
        if (percent > 0) {
            val fill = View(ui.ctx).apply {
                background = ui.rounded(if (currency == AccountingCurrency.CDF) R.color.cdf else R.color.usd, 999)
            }
            addView(fill, ui.lp(width = 0, height = ViewGroup.LayoutParams.MATCH_PARENT, weight = percent.toFloat()))
        }
    }

    private fun currencyBadge(currency: AccountingCurrency): TextView {
        val usd = currency == AccountingCurrency.USD
        return ui.text(currency.name, 11f, if (usd) R.color.usd else R.color.cdf, bold = true).apply {
            background = ui.rounded(if (usd) R.color.usd_highlight else R.color.cdf_highlight, 6)
            setPadding(ui.dp(8), ui.dp(3), ui.dp(8), ui.dp(3))
        }
    }

    private fun balanceTile(title: String, value: String): View = ui.vertical().apply {
        background = ui.rounded(R.color.surface_offset, 12)
        setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(10))
        addView(ui.text(title, 11f, R.color.text_muted))
        addView(ui.text(value, 14f, bold = true), ui.lp(top = 2))
    }

    private fun copyButton(iban: String, currency: AccountingCurrency): View = ImageView(ui.ctx).apply {
        setImageResource(R.drawable.ic_copy)
        ImageViewCompat.setImageTintList(this, ColorStateList.valueOf(ui.color(R.color.text)))
        background = ui.rounded(R.color.surface, 22, R.color.border)
        setPadding(ui.dp(13), ui.dp(13), ui.dp(13), ui.dp(13))
        contentDescription = "${label("bank.accounts.copy_iban")} ${currency.name}"
        ui.ripple(this)
        setOnClickListener {
            ui.ctx.getSystemService(ClipboardManager::class.java)
                ?.setPrimaryClip(ClipData.newPlainText(label("bank.accounts.local_id"), iban))
            onMessage(label("bank.accounts.iban_copied"))
        }
    }

    private fun actionButton(icon: String, text: String, dashed: Boolean, action: () -> Unit): View = ui.horizontal().apply {
        gravity = Gravity.CENTER
        minimumHeight = ui.dp(if (dashed) 52 else 44)
        background = if (dashed) {
            ui.rounded(null, 16, R.color.primary, strokeDp = 1.5f, dashed = true)
        } else {
            ui.rounded(R.color.surface, 16, R.color.border)
        }
        setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(8))
        addView(ui.icon(icon, 18, R.color.primary))
        addView(ui.text(text, 14f, R.color.primary, bold = true), ui.lp(width = WRAP, start = 8))
        ui.ripple(this)
        setOnClickListener { action() }
    }

    private fun card(): LinearLayout = ui.vertical().apply {
        background = ui.rounded(R.color.surface, 20, R.color.border)
        setPadding(ui.dp(16), ui.dp(16), ui.dp(16), ui.dp(16))
    }

    private fun sectionLabel(text: String): TextView = ui.text(text, 11f, R.color.text_muted, bold = true).apply {
        isAllCaps = true
        letterSpacing = 0.06f
    }

    private fun money(amount: String?, currency: AccountingCurrency?): String =
        AccountDisplayFormatter.money(amount, currency, languageCode) ?: "—"

    private companion object {
        const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
        const val HERO_CHIP_FILL = 0x24FFFFFF
    }
}
