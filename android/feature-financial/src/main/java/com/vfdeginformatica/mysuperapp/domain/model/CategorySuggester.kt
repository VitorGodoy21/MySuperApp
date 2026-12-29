package com.vfdeginformatica.mysuperapp.domain.model

import java.text.Normalizer

/** Lançamento anterior usado para sugerir categorias pelo título e gastos comuns. */
data class CategoryHistoryEntry(
    val title: String,
    val transactionType: String,
    val categoryIds: List<String>,
    /** Segundos desde a época; lançamentos sem data ficam por último. */
    val dateSeconds: Long,
    val cardId: String = "",
    val paymentMethod: String = "",
    /** Compra avulsa: sem recorrência, sem parcelas e não é pagamento de fatura. */
    val isOneOff: Boolean = false,
)

/**
 * Sugere as categorias do lançamento anterior mais parecido com o título digitado. Só compara
 * títulos (sem acento, caixa e espaços repetidos); a sugestão nunca é aplicada sozinha.
 */
object CategorySuggester {
    private const val MIN_TITLE_LENGTH = 3
    private val MARKS = Regex("\\p{M}+")
    private val SPACES = Regex("\\s+")

    fun normalize(title: String): String =
        Normalizer.normalize(title, Normalizer.Form.NFD)
            .replace(MARKS, "")
            .lowercase()
            .replace(SPACES, " ")
            .trim()

    /**
     * Ids das categorias sugeridas, limitados a [validCategoryIds]. Título igual vence título que
     * começa igual, que vence título que apenas contém o texto; no empate, o mais recente.
     */
    fun suggest(
        title: String,
        transactionType: String,
        history: List<CategoryHistoryEntry>,
        validCategoryIds: Set<String>,
    ): List<String> {
        val query = normalize(title)
        if (query.length < MIN_TITLE_LENGTH) return emptyList()

        return history.asSequence()
            .filter { it.transactionType == transactionType }
            .mapNotNull { entry ->
                val categories = entry.categoryIds.filter { it in validCategoryIds }
                val score = score(query, normalize(entry.title))
                if (categories.isEmpty() || score == 0) null else Triple(score, entry.dateSeconds, categories)
            }
            .maxWithOrNull(compareBy<Triple<Int, Long, List<String>>> { it.first }.thenBy { it.second })
            ?.third
            .orEmpty()
    }

    private fun score(query: String, candidate: String): Int = when {
        candidate.length < MIN_TITLE_LENGTH -> 0
        candidate == query -> 3
        candidate.startsWith(query) || query.startsWith(candidate) -> 2
        candidate.contains(query) || query.contains(candidate) -> 1
        else -> 0
    }
}
