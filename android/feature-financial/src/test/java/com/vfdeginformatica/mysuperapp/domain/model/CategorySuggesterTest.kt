package com.vfdeginformatica.mysuperapp.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CategorySuggesterTest {

    private val valid = setOf("mercado", "lazer", "transporte", "salario")

    private fun entry(title: String, vararg categories: String, date: Long = 100, type: String = "EXPENSE") =
        CategoryHistoryEntry(title, type, categories.toList(), date)

    private fun suggest(title: String, history: List<CategoryHistoryEntry>, type: String = "EXPENSE") =
        CategorySuggester.suggest(title, type, history, valid)

    @Test
    fun `matches ignoring accents, case and repeated spaces`() {
        val history = listOf(entry("Pão de  Açúcar", "mercado"))

        assertEquals(listOf("mercado"), suggest("  pao de acucar ", history))
    }

    @Test
    fun `exact title wins over a longer one, even when the longer is more recent`() {
        val history = listOf(
            entry("Uber", "transporte", date = 10),
            entry("Uber Eats", "lazer", date = 99),
        )

        assertEquals(listOf("transporte"), suggest("uber", history))
        assertEquals(listOf("lazer"), suggest("uber eats", history))
    }

    @Test
    fun `among equally good matches the most recent one is used`() {
        val history = listOf(
            entry("Mercado", "lazer", date = 10),
            entry("Mercado", "mercado", date = 20),
        )

        assertEquals(listOf("mercado"), suggest("Mercado", history))
    }

    @Test
    fun `partial typing suggests from a title that starts the same`() {
        val history = listOf(entry("Netflix assinatura", "lazer"))

        assertEquals(listOf("lazer"), suggest("netf", history))
        assertEquals(listOf("lazer"), suggest("assinatura", history))
    }

    @Test
    fun `nothing is suggested for short titles, other types or unrelated titles`() {
        val history = listOf(
            entry("Uber", "transporte"),
            entry("Salário", "salario", type = "INCOME"),
        )

        assertTrue(suggest("ub", history).isEmpty())
        assertTrue(suggest("salario", history).isEmpty())
        assertEquals(listOf("salario"), suggest("salario", history, type = "INCOME"))
        assertTrue(suggest("farmácia", history).isEmpty())
    }

    @Test
    fun `deleted categories are dropped and an entry left without any is skipped`() {
        val history = listOf(
            entry("Cinema", "apagada", date = 50),
            entry("Cinema", "apagada", "lazer", date = 10),
        )

        assertEquals(listOf("lazer"), suggest("cinema", history))
    }
}
