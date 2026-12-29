package com.vfdeginformatica.mysuperapp.domain.use_case.financial.transaction

import com.google.firebase.Timestamp
import com.vfdeginformatica.mysuperapp.common.Resource
import com.vfdeginformatica.mysuperapp.data.remote.dto.TransactionDto
import com.vfdeginformatica.mysuperapp.domain.model.CategoryHistoryEntry
import com.vfdeginformatica.mysuperapp.domain.model.FinancialTotals
import com.vfdeginformatica.mysuperapp.domain.repository.TransactionRepository
import javax.inject.Inject

/**
 * Lançamentos recentes com título (últimos [HISTORY_DAYS] dias, mais os recorrentes),
 * para sugerir categorias e gastos comuns no novo lançamento. Falha de leitura vira lista vazia: a sugestão é
 * um atalho e não pode impedir o lançamento.
 */
class GetCategoryHistoryUseCase @Inject constructor(
    private val repository: TransactionRepository
) {
    suspend operator fun invoke(now: Timestamp = Timestamp.now()): List<CategoryHistoryEntry> {
        val start = Timestamp(now.seconds - HISTORY_DAYS * SECONDS_PER_DAY, 0)
        val end = Timestamp(now.seconds + SECONDS_PER_DAY, 0)

        val recent = (repository.getTransactions(start, end) as? Resource.Success)?.data.orEmpty()
        val recurring = (repository.getRecurringTransactions() as? Resource.Success)?.data.orEmpty()

        return (recent + recurring).mapNotNull { it.toEntry() }
    }

    private fun TransactionDto.toEntry(): CategoryHistoryEntry? {
        val name = title.orEmpty()
        if (name.isBlank()) return null
        return CategoryHistoryEntry(
            title = name,
            transactionType = transactionType ?: "EXPENSE",
            categoryIds = category.orEmpty(),
            dateSeconds = transactionDate?.seconds ?: 0L,
            cardId = cardId.orEmpty(),
            paymentMethod = paymentMethod,
            isOneOff = !isRecurring && installmentGroupId == null && (installments ?: 1) <= 1 &&
                paymentMethod != FinancialTotals.INVOICE_PAYMENT,
        )
    }

    companion object {
        const val HISTORY_DAYS = 180L
        private const val SECONDS_PER_DAY = 86_400L
    }
}
