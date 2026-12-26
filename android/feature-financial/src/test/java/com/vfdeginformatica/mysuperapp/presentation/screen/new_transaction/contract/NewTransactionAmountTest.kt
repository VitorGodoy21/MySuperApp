package com.vfdeginformatica.mysuperapp.presentation.screen.new_transaction.contract

import com.vfdeginformatica.mysuperapp.data.remote.dto.CardDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class NewTransactionAmountTest {

    private val card = CardDto(id = "c1", bank = "Banco", paymentMethods = listOf("DEBIT", "CREDIT"), closingDay = 5)

    private fun credit(
        amount: String,
        installments: String,
        mode: AmountMode = AmountMode.TOTAL,
        recurring: Boolean = false,
        date: LocalDate = LocalDate.of(2026, 12, 26),
    ) = NewTransactionUiState(
        transactionType = TransactionType.EXPENSE,
        availableCards = listOf(card),
        cardId = "c1",
        paymentMethod = "CREDIT",
        amount = amount,
        installments = installments,
        amountMode = mode,
        isRecurring = recurring,
        date = date,
    )

    // O separador de moeda varia (espaço comum ou não separável) conforme a JVM.
    private fun String?.plain() = this?.replace('\u00A0', ' ')

    @Test
    fun `amount typed as total is split and the remainder goes to the last installment`() {
        val state = credit(amount = "10000", installments = "3")

        assertEquals(10000L, state.totalCents)
        assertEquals(3333L, state.installmentCents)
        assertEquals(3334L, state.lastInstallmentCents)
        assertEquals(100.0, state.amountValue, 0.0)
        assertEquals("2x de R$ 33,33 + 1x de R$ 33,34 = R$ 100,00", state.installmentSummary.plain())
    }

    @Test
    fun `amount typed as installment is multiplied and every installment is exact`() {
        val state = credit(amount = "10000", installments = "10", mode = AmountMode.INSTALLMENT)

        assertEquals(100000L, state.totalCents)
        assertEquals(10000L, state.installmentCents)
        assertEquals(10000L, state.lastInstallmentCents)
        assertEquals(1000.0, state.amountValue, 0.0)
        assertEquals("10x de R$ 100,00 = R$ 1.000,00", state.installmentSummary.plain())
    }

    @Test
    fun `installment mode is ignored outside an installment purchase`() {
        val single = credit(amount = "5000", installments = "1", mode = AmountMode.INSTALLMENT)
        val recurring = credit(amount = "5000", installments = "10", mode = AmountMode.INSTALLMENT, recurring = true)
        val debit = credit(amount = "5000", installments = "10", mode = AmountMode.INSTALLMENT)
            .copy(paymentMethod = "DEBIT")

        listOf(single, recurring, debit).forEach { state ->
            assertEquals(5000L, state.totalCents)
            assertNull(state.installmentSummary)
        }
    }

    @Test
    fun `no summary while the amount is empty`() {
        assertNull(credit(amount = "", installments = "6").installmentSummary)
    }

    @Test
    fun `invoice hint follows the closing day of the card`() {
        val beforeClosing = credit("1000", "1", date = LocalDate.of(2026, 12, 4))
        val onClosing = credit("1000", "1", date = LocalDate.of(2026, 12, 5))

        assertEquals("Entra na fatura de dezembro (fecha dia 5)", beforeClosing.invoiceHint)
        assertEquals("Entra na fatura de janeiro de 2027 (fecha dia 5)", onClosing.invoiceHint)
    }

    @Test
    fun `invoice hint shows first and last invoice for installments and the start for recurring`() {
        val installments = credit("1000", "10", date = LocalDate.of(2026, 3, 10))
        val recurring = credit("1000", "1", recurring = true, date = LocalDate.of(2026, 3, 10))

        assertEquals(
            "1ª parcela na fatura de abril, última na de janeiro de 2027 (fecha dia 5)",
            installments.invoiceHint
        )
        assertEquals("Entra em todas as faturas a partir de abril (fecha dia 5)", recurring.invoiceHint)
    }

    @Test
    fun `invoice hint omits the closing day when the card has none and is absent outside credit`() {
        val noClosing = credit("1000", "1", date = LocalDate.of(2026, 3, 28))
            .copy(availableCards = listOf(card.copy(closingDay = 0)))
        val debit = credit("1000", "1").copy(paymentMethod = "DEBIT")
        val income = credit("1000", "1").copy(transactionType = TransactionType.INCOME)

        assertEquals("Entra na fatura de março", noClosing.invoiceHint)
        assertNull(debit.invoiceHint)
        assertNull(income.invoiceHint)
    }
}
