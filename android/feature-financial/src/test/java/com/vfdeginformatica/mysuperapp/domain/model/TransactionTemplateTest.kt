package com.vfdeginformatica.mysuperapp.domain.model

import com.vfdeginformatica.mysuperapp.common.Resource
import com.vfdeginformatica.mysuperapp.domain.repository.FakeTransactionTemplateRepository
import com.vfdeginformatica.mysuperapp.domain.use_case.financial.transaction.GetTransactionTemplatesUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.financial.transaction.SaveTransactionTemplateUseCase
import com.vfdeginformatica.mysuperapp.presentation.screen.new_transaction.contract.TransactionType
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TransactionTemplateTest {

    private fun purchase(
        title: String,
        date: Long,
        card: String = "nubank",
        method: String = "CREDIT",
        categories: List<String> = listOf("mercado"),
        oneOff: Boolean = true,
        type: String = "EXPENSE",
    ) = CategoryHistoryEntry(title, type, categories, date, card, method, oneOff)

    private fun suggest(history: List<CategoryHistoryEntry>, pinned: List<TransactionTemplate> = emptyList(), limit: Int = 8) =
        TransactionTemplateSuggester.suggest(history, TransactionType.EXPENSE, pinned, limit)

    @Test
    fun `repeated one-off purchases become suggestions ordered by frequency`() {
        val history = listOf(
            purchase("Uber", 10), purchase("uber", 20), purchase("UBER ", 30),
            purchase("Mercado", 40), purchase("Mercado", 50),
            purchase("Presente", 60),
        )

        assertEquals(listOf("UBER", "Mercado"), suggest(history).map { it.title })
    }

    @Test
    fun `a suggestion copies categories, card and method from the most recent purchase`() {
        val history = listOf(
            purchase("Mercado", 10, card = "nubank", method = "CREDIT", categories = listOf("mercado")),
            purchase("mercado", 30, card = "inter", method = "DEBIT", categories = listOf("casa", "mercado")),
            purchase("Mercado", 20, card = "nubank", method = "CREDIT", categories = emptyList()),
        )

        assertEquals(
            listOf(
                TransactionTemplate(
                    title = "mercado", type = TransactionType.EXPENSE,
                    categoryIds = listOf("casa", "mercado"), cardId = "inter", paymentMethod = "DEBIT"
                )
            ),
            suggest(history)
        )
    }

    @Test
    fun `recurring, installment and other-type entries never count`() {
        val history = listOf(
            purchase("Netflix", 10, oneOff = false), purchase("Netflix", 20, oneOff = false),
            purchase("Salário", 10, type = "INCOME"), purchase("Salário", 20, type = "INCOME"),
            purchase("Uber", 10), purchase("Uber", 20, oneOff = false),
        )

        assertTrue(suggest(history).isEmpty())
    }

    @Test
    fun `titles already pinned are not suggested again and the limit is respected`() {
        val history = listOf("Uber", "Mercado", "Rolê").flatMap { title -> List(2) { purchase(title, 10L + it) } }
        val pinned = listOf(TransactionTemplate(id = "t1", title = "ROLE", type = TransactionType.EXPENSE))

        assertEquals(setOf("Uber", "Mercado"), suggest(history, pinned).map { it.title }.toSet())
        assertEquals(1, suggest(history, pinned, limit = 1).size)
    }

    @Test
    fun `saving a title that is already pinned replaces the old shortcut`() = runTest {
        val repository = FakeTransactionTemplateRepository(
            listOf(
                TransactionTemplate(id = "old", title = "Mercado", type = TransactionType.EXPENSE, cardId = "nubank"),
                TransactionTemplate(id = "income", title = "Mercado", type = TransactionType.INCOME),
            )
        )

        val result = SaveTransactionTemplateUseCase(repository)(
            TransactionTemplate(id = "ignored", title = "  mercado ", type = TransactionType.EXPENSE, cardId = "inter")
        )

        assertEquals("mercado", (result as Resource.Success).data?.title)
        assertEquals(listOf("income", result.data?.id), repository.stored.map { it.id })
        assertEquals("inter", repository.stored.last().cardId)
    }

    @Test
    fun `saving fails without touching existing shortcuts when the title is blank or the write fails`() = runTest {
        val existing = TransactionTemplate(id = "old", title = "Mercado", type = TransactionType.EXPENSE)
        val repository = FakeTransactionTemplateRepository(listOf(existing))
        val save = SaveTransactionTemplateUseCase(repository)

        assertTrue(save(existing.copy(title = "   ")) is Resource.Error)
        repository.addFails = true
        assertTrue(save(existing.copy(cardId = "inter")) is Resource.Error)
        repository.addFails = false
        repository.readFails = true
        assertTrue(save(existing.copy(cardId = "inter")) is Resource.Error)

        assertEquals(listOf(existing), repository.stored)
    }

    @Test
    fun `listing returns only the requested type in alphabetical order and survives read errors`() = runTest {
        val repository = FakeTransactionTemplateRepository(
            listOf(
                TransactionTemplate(id = "1", title = "uber", type = TransactionType.EXPENSE),
                TransactionTemplate(id = "2", title = "Freela", type = TransactionType.INCOME),
                TransactionTemplate(id = "3", title = "Mercado", type = TransactionType.EXPENSE),
            )
        )
        val get = GetTransactionTemplatesUseCase(repository)

        assertEquals(listOf("Mercado", "uber"), get(TransactionType.EXPENSE).map { it.title })
        repository.readFails = true
        assertTrue(get(TransactionType.EXPENSE).isEmpty())
    }
}
