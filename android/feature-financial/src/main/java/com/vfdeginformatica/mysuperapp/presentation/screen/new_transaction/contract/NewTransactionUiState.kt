package com.vfdeginformatica.mysuperapp.presentation.screen.new_transaction.contract

import com.vfdeginformatica.mysuperapp.data.remote.dto.CardDto
import com.vfdeginformatica.mysuperapp.data.remote.dto.CategoryTransactionDto
import com.vfdeginformatica.mysuperapp.domain.model.InvoiceSchedule
import com.vfdeginformatica.mysuperapp.domain.model.TransactionTemplate
import com.vfdeginformatica.mysuperapp.presentation.common.formatCurrency
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

data class NewTransactionUiState(
    val isLoading: Boolean = false,
    val isLoadingCards: Boolean = false,
    val isLoadingCategories: Boolean = false,
    val errorMessage: String? = null,
    val transactionType: TransactionType = TransactionType.EXPENSE,
    val title: String = "",
    // Valor digitado em centavos, apenas dígitos (ex.: "12480" = R$ 124,80). No parcelado é o
    // total da compra ou o valor de cada parcela, conforme amountMode.
    val amount: String = "",
    val amountMode: AmountMode = AmountMode.TOTAL,
    val description: String = "",
    val date: LocalDate = LocalDate.now(),
    val showDatePicker: Boolean = false,
    val selectedCategories: List<CategoryTransactionDto> = emptyList(),
    val availableCategories: List<CategoryTransactionDto>? = null,
    // Categorias do lançamento anterior mais parecido com o título; só entram com o toque
    val suggestedCategories: List<CategoryTransactionDto> = emptyList(),
    val paymentMethod: String = "",
    val isRecurring: Boolean = false,
    // Expense specific
    val cardId: String = "",
    val invoiceMonth: String = "",
    val installments: String = "1",
    // true quando o usuário escolheu "Outro" e digita o número de parcelas
    val isCustomInstallments: Boolean = false,
    val availableCards: List<CardDto>? = null,
    // Gastos comuns: fixados pelo usuário e sugeridos pelo histórico (compras avulsas repetidas)
    val pinnedTemplates: List<TransactionTemplate> = emptyList(),
    val suggestedTemplates: List<TransactionTemplate> = emptyList(),
    // Ao salvar, fixa este lançamento como gasto comum
    val saveAsCommon: Boolean = false,
    val isSubmitEnabled: Boolean = false
) {
    /** Atalhos do topo da tela: fixados primeiro, depois os sugeridos. */
    val quickEntries: List<TransactionTemplate>
        get() = pinnedTemplates + suggestedTemplates

    /** Faz sentido oferecer "salvar como gasto comum": há título, não é recorrente e ainda não está fixado. */
    val canSaveAsCommon: Boolean
        get() = title.isNotBlank() && !isRecurring &&
            pinnedTemplates.none { it.key == TransactionTemplate(title = title, type = transactionType).key }

    /** Parcelas válidas (1..120) ou null quando vazio/fora da faixa. */
    val installmentsValue: Int?
        get() = installments.toIntOrNull()?.takeIf { it in MIN_INSTALLMENTS..MAX_INSTALLMENTS }

    /** Mensagem de erro do campo manual de parcelas; null quando vazio ou válido. */
    val installmentsError: String?
        get() = if (isCustomInstallments && installments.isNotBlank() && installmentsValue == null) {
            "Informe de $MIN_INSTALLMENTS a $MAX_INSTALLMENTS parcelas"
        } else {
            null
        }

    companion object {
        const val MIN_INSTALLMENTS = 1
        const val MAX_INSTALLMENTS = 120
        val INSTALLMENT_QUICK_OPTIONS: List<Int> = (1..12).toList() + listOf(18, 24, 36, 48)
        private val ptBr: Locale = Locale.forLanguageTag("pt-BR")
    }

    /** Todos os cartões são elegíveis como destino/origem, para receita e despesa. */
    val selectableCards: List<CardDto>
        get() = availableCards.orEmpty()

    val selectedCard: CardDto?
        get() = availableCards?.find { it.id == cardId }

    /** Categorias compatíveis com o tipo de transação selecionado (despesa ou receita). */
    val categoriesForType: List<CategoryTransactionDto>
        get() = availableCategories.orEmpty().filter { it.transactionType == transactionType.name }

    /** Sugestões ainda não escolhidas. */
    val pendingSuggestions: List<CategoryTransactionDto>
        get() = suggestedCategories.filter { suggestion -> selectedCategories.none { it.id == suggestion.id } }

    val isCredit: Boolean
        get() = transactionType == TransactionType.EXPENSE && paymentMethod == "CREDIT"

    /** Compra no crédito em 2 ou mais parcelas: única situação em que [amountMode] vale. */
    val isInstallmentPurchase: Boolean
        get() = isCredit && !isRecurring && (installmentsValue ?: 1) > 1

    val installmentCount: Int
        get() = if (isInstallmentPurchase) installmentsValue ?: 1 else 1

    private val amountCents: Long
        get() = amount.toLongOrNull() ?: 0L

    /** Total da compra em centavos; no modo parcela é o valor digitado vezes as parcelas. */
    val totalCents: Long
        get() = if (isInstallmentPurchase && amountMode == AmountMode.INSTALLMENT) {
            amountCents * installmentCount
        } else {
            amountCents
        }

    /** Valor de cada parcela em centavos, exceto a última, que recebe o resto da divisão. */
    val installmentCents: Long
        get() = totalCents / installmentCount

    val lastInstallmentCents: Long
        get() = totalCents - installmentCents * (installmentCount - 1)

    /** Total da compra em reais (Double, formato aceito pelo Firestore). */
    val amountValue: Double
        get() = totalCents / 100.0

    /** "10x de R$ 10,00 = R$ 100,00"; null fora do parcelado ou sem valor. */
    val installmentSummary: String?
        get() {
            if (!isInstallmentPurchase || totalCents <= 0L) return null
            val each = formatCurrency(installmentCents / 100.0)
            val total = formatCurrency(totalCents / 100.0)
            return if (lastInstallmentCents == installmentCents) {
                "${installmentCount}x de $each = $total"
            } else {
                "${installmentCount - 1}x de $each + 1x de ${formatCurrency(lastInstallmentCents / 100.0)} = $total"
            }
        }

    /** Faturas em que a compra entra; null fora do crédito ou sem cartão. */
    val invoiceSchedule: InvoiceSchedule?
        get() = selectedCard?.takeIf { isCredit }?.let { InvoiceSchedule.of(date, it.closingDay, installmentCount) }

    /** "Entra na fatura de janeiro (fecha dia 5)" e variações para parcelado e recorrente. */
    val invoiceHint: String?
        get() {
            val schedule = invoiceSchedule ?: return null
            val closingDay = selectedCard?.closingDay ?: 0
            val closing = if (closingDay in 1..31) " (fecha dia $closingDay)" else ""
            val first = monthName(schedule.firstMonth)
            return when {
                isRecurring -> "Entra em todas as faturas a partir de $first$closing"
                installmentCount > 1 ->
                    "1ª parcela na fatura de $first, última na de ${monthName(schedule.lastMonth)}$closing"
                else -> "Entra na fatura de $first$closing"
            }
        }

    // O ano só aparece quando não é o da data do lançamento.
    private fun monthName(month: YearMonth): String {
        val name = month.month.getDisplayName(TextStyle.FULL, ptBr)
        return if (month.year == date.year) name else "$name de ${month.year}"
    }
}

enum class TransactionType {
    INCOME, EXPENSE
}

/** O que o valor digitado representa em uma compra parcelada. */
enum class AmountMode {
    TOTAL, INSTALLMENT
}
