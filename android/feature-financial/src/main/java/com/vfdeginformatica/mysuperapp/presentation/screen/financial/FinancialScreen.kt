package com.vfdeginformatica.mysuperapp.presentation.screen.financial

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.vfdeginformatica.mysuperapp.data.mapper.toModel
import com.vfdeginformatica.mysuperapp.domain.model.FinancialTotals.isInvoicePayment
import com.vfdeginformatica.mysuperapp.domain.model.PaidInvoice
import com.vfdeginformatica.mysuperapp.domain.model.RecurrenceEditScope
import com.vfdeginformatica.mysuperapp.domain.model.Transaction
import com.vfdeginformatica.mysuperapp.domain.model.hasOverrideForOccurrence
import com.vfdeginformatica.mysuperapp.presentation.common.EditTransactionDialog
import com.vfdeginformatica.mysuperapp.presentation.common.PayInvoiceDialog
import com.vfdeginformatica.mysuperapp.presentation.common.RecurrenceScopeDialog
import com.vfdeginformatica.mysuperapp.presentation.common.balanceColor
import com.vfdeginformatica.mysuperapp.presentation.common.expenseColor
import com.vfdeginformatica.mysuperapp.presentation.common.formatCurrency
import com.vfdeginformatica.mysuperapp.presentation.common.formatPercent
import com.vfdeginformatica.mysuperapp.presentation.common.incomeColor
import com.vfdeginformatica.mysuperapp.presentation.common.monthLabel
import com.vfdeginformatica.mysuperapp.presentation.common.ptBr
import com.vfdeginformatica.mysuperapp.presentation.common.shortMonthLabel
import com.vfdeginformatica.mysuperapp.presentation.screen.financial.contract.FilterGroupBy
import com.vfdeginformatica.mysuperapp.presentation.screen.financial.contract.FinancialEvent
import com.vfdeginformatica.mysuperapp.presentation.screen.financial.contract.FinancialTab
import com.vfdeginformatica.mysuperapp.presentation.screen.financial.contract.FinancialUiState
import com.vfdeginformatica.mysuperapp.presentation.screen.financial.contract.TransactionNature
import com.vfdeginformatica.mysuperapp.presentation.screen.financial.contract.OTHERS_KEY
import com.vfdeginformatica.mysuperapp.presentation.screen.financial.contract.PaymentMethodFilter
import com.vfdeginformatica.mysuperapp.presentation.screen.financial.contract.PendingRecurringAction
import com.vfdeginformatica.mysuperapp.presentation.screen.financial.contract.TransactionTypeFilter
import com.vfdeginformatica.mysuperapp.presentation.screen.new_transaction.contract.TransactionType
import java.text.SimpleDateFormat

@Composable
fun FinancialScreen(
    uiState: FinancialUiState,
    onEvent: (FinancialEvent) -> Unit,
    onCategoryExpenses: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            TabSelector(uiState, onEvent)
            MonthSelector(uiState, onEvent)
            when (uiState.selectedTab) {
                FinancialTab.MONTH -> MonthContent(uiState, onEvent, onCategoryExpenses)
                FinancialTab.FILTERS -> FiltersContent(uiState, onEvent)
            }
        }

        if (uiState.isLoading || uiState.isLoadingProjection) {
            CircularProgressIndicator(Modifier.align(Alignment.Center))
        }

        if (!uiState.isLoading && uiState.errorMessage != null) {
            Text(
                text = uiState.errorMessage,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .align(Alignment.Center)
            )
        }
    }

    uiState.payingInvoice?.let { invoice ->
        PayInvoiceDialog(
            invoice = invoice,
            isSaving = uiState.isPayingInvoice,
            onDismiss = { onEvent(FinancialEvent.OnPayInvoiceDismiss) },
            onConfirm = { amount, date -> onEvent(FinancialEvent.OnPayInvoiceConfirm(amount, date)) }
        )
    }

    uiState.editingTransaction?.let { transaction ->
        EditTransactionDialog(
            transaction = transaction,
            availableCategories = uiState.availableCategories.map { it.toModel() },
            isSaving = uiState.isSavingEdit,
            onDismiss = { onEvent(FinancialEvent.OnEditDismiss) },
            onConfirm = { title, amount, categoryIds ->
                onEvent(FinancialEvent.OnEditConfirm(title, amount, categoryIds))
            },
            onDelete = { onEvent(FinancialEvent.OnDeleteTransaction) },
            onMakeCommon = { title, categoryIds ->
                onEvent(FinancialEvent.OnMakeCommon(title, categoryIds))
            }
        )
        uiState.pendingRecurringAction?.let { action ->
            RecurrenceScopeDialog(
                transaction = transaction,
                isDelete = action is PendingRecurringAction.Delete,
                isSaving = uiState.isSavingEdit,
                onScope = { onEvent(FinancialEvent.OnRecurringScopeConfirm(it)) },
                onDismiss = { onEvent(FinancialEvent.OnRecurringScopeDismiss) }
            )
        }
    }
}

@Composable
private fun TabSelector(
    uiState: FinancialUiState,
    onEvent: (FinancialEvent) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FilterChip(
            selected = uiState.selectedTab == FinancialTab.MONTH,
            onClick = { onEvent(FinancialEvent.OnTabChanged(FinancialTab.MONTH)) },
            label = { Text("Mês", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center) },
            modifier = Modifier.weight(1f)
        )
        FilterChip(
            selected = uiState.selectedTab == FinancialTab.FILTERS,
            onClick = { onEvent(FinancialEvent.OnTabChanged(FinancialTab.FILTERS)) },
            label = {
                Text("Filtros", modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            },
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun MonthSelector(
    uiState: FinancialUiState,
    onEvent: (FinancialEvent) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        IconButton(onClick = { onEvent(FinancialEvent.OnPreviousMonth) }) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Mês anterior")
        }
        Text(text = monthLabel(uiState.selectedMonth), style = MaterialTheme.typography.titleMedium)
        IconButton(onClick = { onEvent(FinancialEvent.OnNextMonth) }) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Próximo mês")
        }
    }
}

// ---------------------------------------------------------------------------
// Aba Mês: resumo detalhado + lista recolhível
// ---------------------------------------------------------------------------

@Composable
private fun MonthContent(
    uiState: FinancialUiState,
    onEvent: (FinancialEvent) -> Unit,
    onCategoryExpenses: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 96.dp)
    ) {
        item { SummaryCard(uiState, onEvent) }

        if (uiState.invoiceByCard.isNotEmpty()) {
            item { InvoiceByCardCard(uiState, onEvent) }
        }

        if (uiState.totalExpense > 0.0) {
            item { PaymentMethodBreakdownCard(uiState) }
            item { ExpenseNatureCard(uiState) }
            if (uiState.expenseByCategory.isNotEmpty()) {
                item { TopCategoriesCard(uiState, onCategoryExpenses) }
            }
            if (uiState.expenseByCard.isNotEmpty()) {
                item { ExpenseByCardCard(uiState) }
            }
        }

        item {
            HorizontalDivider()
            TextButton(
                onClick = { onEvent(FinancialEvent.OnToggleMonthList) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    if (uiState.isMonthListExpanded) {
                        "Ocultar transações"
                    } else {
                        "Ver transações (${uiState.transactions.size})"
                    }
                )
            }
        }

        if (uiState.isMonthListExpanded) {
            transactionItems(uiState.transactions, uiState, onEvent, "Nenhuma transação no período")
        }
    }
}

@Composable
private fun SummaryCard(
    uiState: FinancialUiState,
    onEvent: (FinancialEvent) -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(text = "Saldo do período", style = MaterialTheme.typography.labelLarge)
            Text(
                text = formatCurrency(uiState.balance),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = balanceColor(uiState.balance)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(text = "Receitas", style = MaterialTheme.typography.labelMedium)
                    Text(
                        text = formatCurrency(uiState.totalIncome),
                        color = incomeColor,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(text = "Despesas", style = MaterialTheme.typography.labelMedium)
                    Text(
                        text = formatCurrency(uiState.cashExpense),
                        color = expenseColor,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            Text(
                text = "Débito ${formatCurrency(uiState.debitExpense)} • " +
                        "Faturas ${formatCurrency(uiState.paidInvoiceTotal)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            uiState.paidInvoices.forEach { invoice ->
                PaidInvoiceRow(invoice, uiState, onEvent)
            }
            Text(
                text = "Compras no crédito do mês: ${formatCurrency(uiState.creditExpense)} " +
                        "(entram na próxima fatura)",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * Linha de uma fatura que sai da conta no mês: cartão, mês da fatura, vencimento e total, com
 * o botão "Pagar" enquanto estiver em aberto ou a data/valor do pagamento quando quitada.
 */
@Composable
private fun PaidInvoiceRow(
    invoice: PaidInvoice,
    uiState: FinancialUiState,
    onEvent: (FinancialEvent) -> Unit
) {
    val canOpen = invoice.cardId.isNotBlank()
    val due = invoice.invoiceDueDate.takeIf { it > 0 }?.let { " • vence dia $it" }.orEmpty()
    val paidOn = invoice.payment?.date?.toDate()?.let { SimpleDateFormat("dd/MM", ptBr).format(it) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .let { m -> if (canOpen) m.clickable { onEvent(FinancialEvent.OnPaidInvoiceClicked(invoice.cardId)) } else m },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "${invoice.bank} • Fatura de ${shortMonthLabel(invoice.invoiceMonth)}$due",
                style = MaterialTheme.typography.bodySmall
            )
            Text(
                text = if (invoice.isPaid) {
                    "Paga${paidOn?.let { " em $it" }.orEmpty()} • ${formatCurrency(invoice.effectiveTotal)}"
                } else {
                    "Em aberto • ${formatCurrency(invoice.projectedTotal)}"
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (invoice.isPaid) incomeColor else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (!invoice.isPaid && canOpen) {
            TextButton(
                enabled = !uiState.isLoadingPaidInvoice,
                onClick = { onEvent(FinancialEvent.OnPayInvoiceClicked(invoice.cardId)) }
            ) { Text("Pagar") }
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick == null) Modifier else Modifier.clickable { onClick() })
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            subtitle?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            content()
        }
    }
}

@Composable
private fun AmountLine(
    label: String,
    value: Double,
    color: Color = MaterialTheme.colorScheme.onSurface,
    trailing: String? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
        trailing?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 8.dp)
            )
        }
        Text(text = formatCurrency(value), color = color, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun ProportionBar(fraction: Double) {
    LinearProgressIndicator(
        progress = { fraction.coerceIn(0.0, 1.0).toFloat() },
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun InvoiceByCardCard(uiState: FinancialUiState, onEvent: (FinancialEvent) -> Unit) {
    SectionCard(
        title = "Fatura de ${monthLabel(uiState.invoiceMonth)}",
        subtitle = "Fatura em aberto: as compras no crédito feitas em ${monthLabel(uiState.selectedMonth)} " +
                "são somadas aqui. Inclui parcelas e recorrentes de crédito. " +
                "Toque num cartão para ver os lançamentos."
    ) {
        uiState.invoiceByCard.entries.forEach { entry ->
            val card = uiState.availableCards.find { it.id == entry.key }
            val closing = card?.takeIf { it.closingDay > 0 }?.let { "fecha dia ${it.closingDay}" }
            val due = card?.takeIf { it.invoiceDueDate > 0 }?.let { "vence dia ${it.invoiceDueDate}" }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onEvent(FinancialEvent.OnCardInvoiceClicked(entry.key)) }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    AmountLine(
                        label = card?.bank ?: "Cartão",
                        value = entry.value,
                        color = expenseColor
                    )
                    val info = listOfNotNull(closing, due).joinToString(" • ")
                    if (info.isNotEmpty()) {
                        Text(
                            text = info,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = "Ver fatura",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (uiState.invoiceByCard.size > 1) {
            HorizontalDivider()
            AmountLine(
                label = "Total das faturas",
                value = uiState.projectedInvoiceTotal,
                color = expenseColor
            )
        }
    }
}

@Composable
private fun PaymentMethodBreakdownCard(uiState: FinancialUiState) {
    val total = uiState.totalExpense
    SectionCard(title = "Despesas por forma de pagamento") {
        AmountLine(
            label = "Crédito",
            value = uiState.creditExpense,
            color = expenseColor,
            trailing = formatPercent(uiState.creditExpense / total * 100)
        )
        ProportionBar(uiState.creditExpense / total)
        AmountLine(
            label = "Débito",
            value = uiState.debitExpense,
            color = expenseColor,
            trailing = formatPercent(uiState.debitExpense / total * 100)
        )
        ProportionBar(uiState.debitExpense / total)
    }
}

@Composable
private fun ExpenseNatureCard(uiState: FinancialUiState) {
    val total = uiState.totalExpense
    SectionCard(title = "Natureza das despesas") {
        AmountLine(
            label = "Recorrentes",
            value = uiState.recurringExpense,
            color = expenseColor,
            trailing = formatPercent(uiState.recurringExpense / total * 100)
        )
        AmountLine(
            label = "Parceladas",
            value = uiState.installmentExpense,
            color = expenseColor,
            trailing = formatPercent(uiState.installmentExpense / total * 100)
        )
        AmountLine(
            label = "Avulsas",
            value = uiState.singleExpense,
            color = expenseColor,
            trailing = formatPercent(uiState.singleExpense / total * 100)
        )
    }
}

@Composable
private fun TopCategoriesCard(uiState: FinancialUiState, onClick: () -> Unit) {
    SectionCard(
        title = "Top categorias de despesa",
        subtitle = "Toque para ver todas • transações com várias categorias contam em cada uma",
        onClick = onClick
    ) {
        uiState.expenseByCategory.forEach { item ->
            val label = when (item.categoryId) {
                null -> "Sem categoria"
                OTHERS_KEY -> "Outras"
                else -> uiState.availableCategories
                    .find { it.id == item.categoryId }?.title ?: "Categoria"
            }
            AmountLine(
                label = label,
                value = item.total,
                color = expenseColor,
                trailing = formatPercent(item.percent)
            )
        }
    }
}

@Composable
private fun ExpenseByCardCard(uiState: FinancialUiState) {
    SectionCard(
        title = "Despesas por cartão",
        subtitle = "Pela data da compra (crédito e débito)"
    ) {
        uiState.expenseByCard.forEach { (cardId, total) ->
            AmountLine(
                label = uiState.availableCards.find { it.id == cardId }?.bank ?: "Cartão",
                value = total,
                color = expenseColor
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Aba Filtros
// ---------------------------------------------------------------------------

@Composable
private fun FiltersContent(
    uiState: FinancialUiState,
    onEvent: (FinancialEvent) -> Unit
) {
    // Busca e chips ficam fixos; só os resultados rolam, então a lista ocupa quase a tela toda.
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedTextField(
            value = uiState.searchQuery,
            onValueChange = { onEvent(FinancialEvent.OnSearchQueryChanged(it)) },
            placeholder = { Text("Pesquisar por nome ou preço") },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            trailingIcon = {
                if (uiState.searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onEvent(FinancialEvent.OnSearchQueryChanged("")) }) {
                        Icon(Icons.Default.Close, contentDescription = "Limpar pesquisa")
                    }
                }
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        QuickFilterRow(uiState, onEvent)
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 96.dp)
        ) {
            item { FilteredTotalsLine(uiState) }

            if (uiState.groupBy != FilterGroupBy.NONE && uiState.groupedTotals.isNotEmpty()) {
                item { GroupedTotalsCard(uiState) }
            }

            transactionItems(
                uiState.filteredTransactions,
                uiState,
                onEvent,
                "Nenhuma transação para os filtros selecionados"
            )
        }
    }

    if (uiState.isFilterSheetOpen) {
        FilterSheet(uiState, onEvent)
    }
}

/**
 * Atalhos dos filtros mais usados e, em seguida, um chip removível para cada outro filtro
 * ligado. O conjunto completo fica na folha aberta por "Filtros".
 */
@Composable
private fun QuickFilterRow(
    uiState: FinancialUiState,
    onEvent: (FinancialEvent) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val count = uiState.activeFilterCount
        FilterChip(
            selected = count > 0,
            onClick = { onEvent(FinancialEvent.OnFilterSheetOpened) },
            label = { Text(if (count > 0) "Filtros ($count)" else "Filtros") },
            leadingIcon = { Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(18.dp)) }
        )
        HideChip("Ocultar recorrentes", TransactionNature.RECURRING, uiState, onEvent)
        HideChip("Ocultar parcelas antigas", TransactionNature.OLDER_INSTALLMENT, uiState, onEvent)
        if (TransactionNature.MONTH_ENTRY in uiState.hiddenNatures) {
            ActiveFilterChip("Lançados no mês ocultos") {
                onEvent(FinancialEvent.OnNatureToggled(TransactionNature.MONTH_ENTRY))
            }
        }

        when (uiState.typeFilter) {
            TransactionTypeFilter.ALL -> Unit
            TransactionTypeFilter.INCOME -> ActiveFilterChip("Receitas") {
                onEvent(FinancialEvent.OnTypeFilterChanged(TransactionTypeFilter.ALL))
            }
            TransactionTypeFilter.EXPENSE -> ActiveFilterChip("Despesas") {
                onEvent(FinancialEvent.OnTypeFilterChanged(TransactionTypeFilter.ALL))
            }
        }
        when (uiState.paymentMethodFilter) {
            PaymentMethodFilter.ALL -> Unit
            PaymentMethodFilter.CREDIT -> ActiveFilterChip("Só crédito") {
                onEvent(FinancialEvent.OnPaymentMethodFilterChanged(PaymentMethodFilter.ALL))
            }
            PaymentMethodFilter.DEBIT -> ActiveFilterChip("Só débito") {
                onEvent(FinancialEvent.OnPaymentMethodFilterChanged(PaymentMethodFilter.ALL))
            }
        }

        uiState.cardFilterId?.let { cardId ->
            val bank = uiState.availableCards.find { it.id == cardId }?.bank ?: "Cartão"
            ActiveFilterChip(bank) { onEvent(FinancialEvent.OnCardFilterChanged(null)) }
        }
        if (uiState.categoryFilterIds.isNotEmpty()) {
            val label = uiState.categoryFilterIds.singleOrNull()
                ?.let { id -> uiState.availableCategories.find { it.id == id }?.title }
                ?: "${uiState.categoryFilterIds.size} categorias"
            ActiveFilterChip(label) { onEvent(FinancialEvent.OnCategoryFilterCleared) }
        }
        when (uiState.groupBy) {
            FilterGroupBy.NONE -> Unit
            FilterGroupBy.CATEGORY -> ActiveFilterChip("Agrupado por categoria") {
                onEvent(FinancialEvent.OnGroupByChanged(FilterGroupBy.NONE))
            }
            FilterGroupBy.CARD -> ActiveFilterChip("Agrupado por cartão") {
                onEvent(FinancialEvent.OnGroupByChanged(FilterGroupBy.NONE))
            }
        }
    }
}

/** Atalho do grupo "Mostrar" da folha: ligado = o grupo está oculto. */
@Composable
private fun HideChip(
    label: String,
    nature: TransactionNature,
    uiState: FinancialUiState,
    onEvent: (FinancialEvent) -> Unit
) {
    val hidden = nature in uiState.hiddenNatures
    FilterChip(
        selected = hidden,
        onClick = { onEvent(FinancialEvent.OnNatureToggled(nature)) },
        // Ocultar o único grupo ainda visível deixaria a lista sempre vazia.
        enabled = !uiState.isLastVisible(nature),
        label = { Text(label) },
        leadingIcon = if (hidden) {
            { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
        } else {
            null
        }
    )
}

/** Filtro ligado na folha; tocar remove. */
@Composable
private fun ActiveFilterChip(label: String, onRemove: () -> Unit) {
    InputChip(
        selected = true,
        onClick = onRemove,
        label = { Text(label) },
        trailingIcon = {
            Icon(Icons.Default.Close, contentDescription = "Remover filtro", modifier = Modifier.size(18.dp))
        }
    )
}

@Composable
private fun FilteredTotalsLine(uiState: FinancialUiState) {
    val count = uiState.filteredTransactions.size
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (count == 1) "1 transação" else "$count transações",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "Saldo ${formatCurrency(uiState.filteredBalance)}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = balanceColor(uiState.filteredBalance)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Receitas ${formatCurrency(uiState.filteredIncome)}",
                style = MaterialTheme.typography.bodySmall,
                color = incomeColor
            )
            Text(
                text = "Despesas ${formatCurrency(uiState.filteredExpense)}",
                style = MaterialTheme.typography.bodySmall,
                color = expenseColor
            )
        }
        HorizontalDivider(modifier = Modifier.padding(top = 6.dp))
    }
}

// ---------------------------------------------------------------------------
// Folha com todos os filtros (as alterações valem na hora)
// ---------------------------------------------------------------------------

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun FilterSheet(
    uiState: FinancialUiState,
    onEvent: (FinancialEvent) -> Unit
) {
    val dismiss = { onEvent(FinancialEvent.OnFilterSheetDismissed) }
    ModalBottomSheet(
        onDismissRequest = dismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Filtros", style = MaterialTheme.typography.titleLarge)
                TextButton(
                    onClick = { onEvent(FinancialEvent.OnClearFilters) },
                    enabled = uiState.hasActiveFilters || uiState.groupBy != FilterGroupBy.NONE
                ) {
                    Text("Limpar")
                }
            }
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                FilterSection("Tipo") {
                    SegmentedChoice(
                        options = listOf(
                            TransactionTypeFilter.ALL to "Todas",
                            TransactionTypeFilter.INCOME to "Receitas",
                            TransactionTypeFilter.EXPENSE to "Despesas"
                        ),
                        selected = uiState.typeFilter,
                        onSelect = { onEvent(FinancialEvent.OnTypeFilterChanged(it)) }
                    )
                }
                FilterSection("Forma de pagamento") {
                    SegmentedChoice(
                        options = listOf(
                            PaymentMethodFilter.ALL to "Todas",
                            PaymentMethodFilter.CREDIT to "Crédito",
                            PaymentMethodFilter.DEBIT to "Débito"
                        ),
                        selected = uiState.paymentMethodFilter,
                        onSelect = { onEvent(FinancialEvent.OnPaymentMethodFilterChanged(it)) }
                    )
                }
                FilterSection(
                    title = "Mostrar",
                    hint = "Desligue um grupo para ocultá-lo. Parcelas antigas são da 2ª em diante; " +
                        "a 1ª parcela de uma compra conta como lançada no mês."
                ) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        natureLabels.forEach { (nature, label) ->
                            val visible = nature !in uiState.hiddenNatures
                            FilterChip(
                                selected = visible,
                                onClick = { onEvent(FinancialEvent.OnNatureToggled(nature)) },
                                enabled = !uiState.isLastVisible(nature),
                                label = { Text(label) },
                                leadingIcon = if (visible) {
                                    { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
                                } else {
                                    null
                                }
                            )
                        }
                    }
                }
                FilterSection(
                    title = if (uiState.categoryFilterIds.isEmpty()) {
                        "Categorias"
                    } else {
                        "Categorias (${uiState.categoryFilterIds.size})"
                    }
                ) {
                    if (uiState.categoriesForFilter.isEmpty()) {
                        Text(
                            text = "Nenhuma categoria para o tipo selecionado",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            uiState.categoriesForFilter.forEach { category ->
                                val id = category.id ?: return@forEach
                                FilterChip(
                                    selected = id in uiState.categoryFilterIds,
                                    onClick = { onEvent(FinancialEvent.OnCategoryFilterToggled(id)) },
                                    label = { Text(category.title) }
                                )
                            }
                        }
                    }
                }
                if (uiState.availableCards.isNotEmpty()) {
                    FilterSection("Cartão") {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = uiState.cardFilterId == null,
                                onClick = { onEvent(FinancialEvent.OnCardFilterChanged(null)) },
                                label = { Text("Todos") }
                            )
                            uiState.availableCards.forEach { card ->
                                FilterChip(
                                    selected = uiState.cardFilterId == card.id,
                                    onClick = { onEvent(FinancialEvent.OnCardFilterChanged(card.id)) },
                                    label = { Text(card.bank) }
                                )
                            }
                        }
                    }
                }
                FilterSection("Agrupar por") {
                    SegmentedChoice(
                        options = listOf(
                            FilterGroupBy.NONE to "Nenhum",
                            FilterGroupBy.CATEGORY to "Categoria",
                            FilterGroupBy.CARD to "Cartão"
                        ),
                        selected = uiState.groupBy,
                        onSelect = { onEvent(FinancialEvent.OnGroupByChanged(it)) }
                    )
                }
            }
            val results = uiState.filteredTransactions.size
            Button(
                onClick = dismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp)
            ) {
                Text(if (results == 1) "Ver 1 resultado" else "Ver $results resultados")
            }
        }
    }
}

private val natureLabels = listOf(
    TransactionNature.RECURRING to "Recorrentes",
    TransactionNature.OLDER_INSTALLMENT to "Parcelas antigas",
    TransactionNature.MONTH_ENTRY to "Lançados no mês"
)

@Composable
private fun FilterSection(title: String, hint: String? = null, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text = title, style = MaterialTheme.typography.labelLarge)
        content()
        if (hint != null) {
            Text(
                text = hint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> SegmentedChoice(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        options.forEachIndexed { index, (value, label) ->
            SegmentedButton(
                selected = value == selected,
                onClick = { onSelect(value) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                label = { Text(label, maxLines = 1) }
            )
        }
    }
}
@Composable
private fun GroupedTotalsCard(uiState: FinancialUiState) {
    val title = when (uiState.groupBy) {
        FilterGroupBy.CATEGORY -> "Totais por categoria"
        FilterGroupBy.CARD -> "Totais por cartão"
        FilterGroupBy.NONE -> ""
    }
    SectionCard(title = title) {
        uiState.groupedTotals.forEach { group ->
            val label = when (uiState.groupBy) {
                FilterGroupBy.CATEGORY -> group.key?.let { id ->
                    uiState.availableCategories.find { it.id == id }?.title
                } ?: "Sem categoria"

                FilterGroupBy.CARD -> group.key?.let { id ->
                    uiState.availableCards.find { it.id == id }?.bank
                } ?: "Sem cartão"

                FilterGroupBy.NONE -> ""
            }
            AmountLine(label = label, value = group.total, trailing = "${group.count}x")
        }
    }
}

// ---------------------------------------------------------------------------
// Lista de transações (compartilhada pelas duas abas)
// ---------------------------------------------------------------------------

private fun LazyListScope.transactionItems(
    transactions: List<Transaction>,
    uiState: FinancialUiState,
    onEvent: (FinancialEvent) -> Unit,
    emptyMessage: String
) {
    if (!uiState.isLoading && transactions.isEmpty()) {
        item {
            Text(
                text = emptyMessage,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 24.dp)
            )
        }
        return
    }
    items(transactions, key = { "${it.id}-${it.occurrenceMonth}" }) { transaction ->
        TransactionListItem(
            transaction = transaction,
            uiState = uiState,
            onClick = { onEvent(FinancialEvent.OnTransactionClicked(transaction)) }
        )
    }
}

@Composable
private fun TransactionListItem(
    transaction: Transaction,
    uiState: FinancialUiState,
    onClick: (() -> Unit)? = null
) {
    val isIncome = transaction.type == TransactionType.INCOME
    val amountColor = if (isIncome) incomeColor else expenseColor
    val signal = if (isIncome) "+" else "-"

    val cardBank = uiState.availableCards.find { it.id == transaction.cardId }?.bank
    val categories = transaction.categoryIds.mapNotNull { id ->
        uiState.availableCategories.find { it.id == id }?.title
    }
    val dateLabel = transaction.date?.toDate()?.let {
        SimpleDateFormat("dd/MM/yyyy", ptBr).format(it)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .let { m -> if (onClick != null) m.clickable(onClick = onClick) else m }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = transaction.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                val details = buildList {
                    dateLabel?.let { add(it) }
                    cardBank?.let { add(it) }
                    if (categories.isNotEmpty()) add(categories.joinToString(", "))
                }
                if (details.isNotEmpty()) {
                    Text(
                        text = details.joinToString(" • "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "$signal ${formatCurrency(transaction.amount)}",
                    color = amountColor,
                    fontWeight = FontWeight.Bold
                )
                when {
                    transaction.isInvoicePayment -> Text(
                        text = "Pagamento de fatura",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    transaction.isRecurring -> Text(
                        text = if (transaction.hasOverrideForOccurrence) {
                            "Recorrente • ajustado"
                        } else {
                            "Recorrente"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    (transaction.installments ?: 0) > 1 -> Text(
                        text = transaction.installmentNumber?.let {
                            "$it/${transaction.installments}"
                        } ?: "${transaction.installments}x",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun FinancialScreenPreview() {
    FinancialScreen(
        uiState = FinancialUiState(),
        onEvent = {}
    )
}
