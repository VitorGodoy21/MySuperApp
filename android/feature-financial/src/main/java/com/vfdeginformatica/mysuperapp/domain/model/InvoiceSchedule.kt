package com.vfdeginformatica.mysuperapp.domain.model

import com.vfdeginformatica.mysuperapp.domain.use_case.financial.transaction.NewTransactionUseCase
import java.time.LocalDate
import java.time.YearMonth

/** Faturas em que uma compra no crédito entra: a primeira e a da última parcela. */
data class InvoiceSchedule(
    val firstMonth: YearMonth,
    val lastMonth: YearMonth,
) {
    companion object {
        /** Mesma regra de [NewTransactionUseCase.computeInvoiceMonth], uma fatura por parcela. */
        fun of(date: LocalDate, closingDay: Int, installments: Int): InvoiceSchedule {
            val first = NewTransactionUseCase.computeInvoiceMonth(date, closingDay)
            return InvoiceSchedule(first, first.plusMonths((installments.coerceAtLeast(1) - 1).toLong()))
        }
    }
}
