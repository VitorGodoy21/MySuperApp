package com.vfdeginformatica.mysuperapp.presentation.screen.financial.contract

import com.vfdeginformatica.mysuperapp.domain.model.RecurrenceEditScope
import com.vfdeginformatica.mysuperapp.domain.model.Transaction
import java.time.LocalDate

sealed interface FinancialEvent {
    data object OnPreviousMonth : FinancialEvent
    data object OnNextMonth : FinancialEvent
    data object OnRefresh : FinancialEvent
    data class OnTabChanged(val tab: FinancialTab) : FinancialEvent

    // Aba Mês: lista item a item recolhível
    data object OnToggleMonthList : FinancialEvent

    data object OnCategoryExpensesClicked : FinancialEvent

    // Toolbar: abre o relatório mensal do mês selecionado
    data object OnReportClicked : FinancialEvent

    // Aba Mês: abre a fatura do cartão no mês selecionado
    data class OnCardInvoiceClicked(val cardId: String) : FinancialEvent

    // Aba Mês: faturas pagas no mês (resumo) — abrir a fatura paga / registrar pagamento
    data class OnPaidInvoiceClicked(val cardId: String) : FinancialEvent
    data class OnPayInvoiceClicked(val cardId: String) : FinancialEvent
    data class OnPayInvoiceConfirm(val amount: Double, val date: LocalDate) : FinancialEvent
    data object OnPayInvoiceDismiss : FinancialEvent

    // Aba Filtros
    data class OnSearchQueryChanged(val query: String) : FinancialEvent
    data object OnFilterSheetOpened : FinancialEvent
    data object OnFilterSheetDismissed : FinancialEvent
    data class OnTypeFilterChanged(val filter: TransactionTypeFilter) : FinancialEvent
    data class OnPaymentMethodFilterChanged(val filter: PaymentMethodFilter) : FinancialEvent
    data class OnCategoryFilterToggled(val categoryId: String) : FinancialEvent
    data object OnCategoryFilterCleared : FinancialEvent
    data class OnCardFilterChanged(val cardId: String?) : FinancialEvent
    data class OnRecurringFilterChanged(val filter: NatureFilter) : FinancialEvent
    data class OnInstallmentFilterChanged(val filter: NatureFilter) : FinancialEvent
    data class OnGroupByChanged(val groupBy: FilterGroupBy) : FinancialEvent
    data object OnClearFilters : FinancialEvent

    // Edição/exclusão de transações (ex.: ajuste do salário real)
    data class OnTransactionClicked(val transaction: Transaction) : FinancialEvent
    data object OnEditDismiss : FinancialEvent
    data class OnEditConfirm(
        val title: String,
        val amount: Double,
        val categoryIds: List<String>
    ) : FinancialEvent
    data object OnDeleteTransaction : FinancialEvent

    // Recorrentes: escolha do escopo ("só este mês" / "este e próximos")
    data class OnRecurringScopeConfirm(val scope: RecurrenceEditScope) : FinancialEvent
    data object OnRecurringScopeDismiss : FinancialEvent
}

/** Ação pendente sobre uma recorrente, aguardando o usuário escolher o escopo. */
sealed interface PendingRecurringAction {
    data class Update(
        val title: String,
        val amount: Double,
        val categoryIds: List<String>
    ) : PendingRecurringAction
    data object Delete : PendingRecurringAction
}

enum class FinancialTab {
    MONTH, FILTERS
}

enum class TransactionTypeFilter {
    ALL, INCOME, EXPENSE
}

enum class PaymentMethodFilter {
    ALL, CREDIT, DEBIT
}

/**
 * Filtro por natureza (recorrentes ou parceladas): mostrar todas, só elas ou ocultá-las.
 * Em parceladas, [HIDE] oculta apenas as parcelas 2/N em diante.
 */
enum class NatureFilter {
    ALL, ONLY, HIDE
}

enum class FilterGroupBy {
    NONE, CATEGORY, CARD
}