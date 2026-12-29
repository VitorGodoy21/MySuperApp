package com.vfdeginformatica.mysuperapp.domain.model

import com.vfdeginformatica.mysuperapp.presentation.screen.new_transaction.contract.TransactionType

/**
 * Gasto (ou receita) comum: atalho que preenche título, categorias, cartão e método no novo
 * lançamento. Com [id] vazio é uma sugestão calculada do histórico; com [id] foi fixado pelo
 * usuário e está em `transaction_templates`.
 */
data class TransactionTemplate(
    val id: String = "",
    val title: String,
    val type: TransactionType,
    val categoryIds: List<String> = emptyList(),
    val cardId: String = "",
    val paymentMethod: String = "",
) {
    val isPinned: Boolean get() = id.isNotBlank()

    /** Dois atalhos com o mesmo título (sem acento/caixa) e tipo são o mesmo atalho. */
    val key: String get() = "${type.name}:${CategorySuggester.normalize(title)}"
}

/** Sugere gastos comuns a partir de compras avulsas repetidas no histórico. */
object TransactionTemplateSuggester {
    const val MIN_OCCURRENCES = 2
    const val DEFAULT_LIMIT = 8

    /**
     * Títulos avulsos (sem recorrência, parcelas ou pagamento de fatura) que aparecem pelo menos
     * [MIN_OCCURRENCES] vezes, do mais frequente para o menos (empate: o mais recente). Cada
     * sugestão copia categorias, cartão e método do lançamento mais recente com aquele título.
     * Títulos já fixados em [pinned] ficam de fora.
     */
    fun suggest(
        history: List<CategoryHistoryEntry>,
        type: TransactionType,
        pinned: List<TransactionTemplate> = emptyList(),
        limit: Int = DEFAULT_LIMIT,
    ): List<TransactionTemplate> {
        val pinnedKeys = pinned.map { it.key }.toSet()

        return history.asSequence()
            .filter { it.isOneOff && it.transactionType == type.name }
            .groupBy { CategorySuggester.normalize(it.title) }
            .filter { (title, entries) -> title.isNotEmpty() && entries.size >= MIN_OCCURRENCES }
            .map { (_, entries) -> entries.size to entries.maxBy { it.dateSeconds } }
            .sortedWith(
                compareByDescending<Pair<Int, CategoryHistoryEntry>> { it.first }
                    .thenByDescending { it.second.dateSeconds }
            )
            .map { (_, latest) ->
                TransactionTemplate(
                    title = latest.title.trim(),
                    type = type,
                    categoryIds = latest.categoryIds,
                    cardId = latest.cardId,
                    paymentMethod = latest.paymentMethod,
                )
            }
            .filter { it.key !in pinnedKeys }
            .take(limit)
    }
}

/** Atalho com o cartão e o método desta transação e o título/categorias informados. */
fun Transaction.toTemplate(title: String, categoryIds: List<String>): TransactionTemplate =
    TransactionTemplate(
        title = title,
        type = type,
        categoryIds = categoryIds,
        cardId = cardId,
        paymentMethod = paymentMethod,
    )
