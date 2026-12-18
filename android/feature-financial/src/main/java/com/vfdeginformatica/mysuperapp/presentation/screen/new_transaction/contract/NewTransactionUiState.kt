package com.vfdeginformatica.mysuperapp.presentation.screen.new_transaction.contract

import com.vfdeginformatica.mysuperapp.data.remote.dto.CardDto
import com.vfdeginformatica.mysuperapp.data.remote.dto.CategoryTransactionDto
import com.vfdeginformatica.mysuperapp.presentation.common.CurrencyVisualTransformation
import java.time.LocalDate

data class NewTransactionUiState(
    val isLoading: Boolean = false,
    val isLoadingCards: Boolean = false,
    val isLoadingCategories: Boolean = false,
    val errorMessage: String? = null,
    val transactionType: TransactionType = TransactionType.EXPENSE,
    val title: String = "",
    // Valor em centavos, apenas dígitos (ex.: "12480" = R$ 124,80)
    val amount: String = "",
    val description: String = "",
    val date: LocalDate = LocalDate.now(),
    val showDatePicker: Boolean = false,
    val selectedCategories: List<CategoryTransactionDto> = emptyList(),
    val availableCategories: List<CategoryTransactionDto>? = null,
    val paymentMethod: String = "",
    val isRecurring: Boolean = false,
    // Expense specific
    val cardId: String = "",
    val invoiceMonth: String = "",
    val installments: String = "1",
    // true quando o usuário escolheu "Outro…" e digita o número de parcelas
    val isCustomInstallments: Boolean = false,
    val availableCards: List<CardDto>? = null,
    val isSubmitEnabled: Boolean = false
) {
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
    }

    /** Todos os cartões são elegíveis como destino/origem, para receita e despesa. */
    val selectableCards: List<CardDto>
        get() = availableCards.orEmpty()

    /** Categorias compatíveis com o tipo de transação selecionado (despesa ou receita). */
    val categoriesForType: List<CategoryTransactionDto>
        get() = availableCategories.orEmpty().filter { it.transactionType == transactionType.name }

    /** Valor em reais (Double, formato aceito pelo Firestore). */
    val amountValue: Double
        get() = CurrencyVisualTransformation.centsToDouble(amount)
}

enum class TransactionType {
    INCOME, EXPENSE
}