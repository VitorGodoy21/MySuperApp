package com.vfdeginformatica.mysuperapp.domain.use_case.financial.transaction

import com.vfdeginformatica.mysuperapp.common.Resource
import com.vfdeginformatica.mysuperapp.domain.model.TransactionTemplate
import com.vfdeginformatica.mysuperapp.domain.repository.TransactionTemplateRepository
import com.vfdeginformatica.mysuperapp.presentation.screen.new_transaction.contract.TransactionType
import javax.inject.Inject

/** Gastos comuns fixados de um tipo, em ordem alfabética. Falha de leitura vira lista vazia. */
class GetTransactionTemplatesUseCase @Inject constructor(
    private val repository: TransactionTemplateRepository
) {
    suspend operator fun invoke(type: TransactionType): List<TransactionTemplate> =
        (repository.getTemplates() as? Resource.Success)?.data.orEmpty()
            .filter { it.type == type }
            .sortedBy { it.title.lowercase() }
}

/**
 * Fixa um gasto comum. Salvar de novo um título que já existe (mesmo tipo, sem diferenciar
 * acento/caixa) substitui o anterior, para que o atalho reflita o cartão e as categorias atuais.
 */
class SaveTransactionTemplateUseCase @Inject constructor(
    private val repository: TransactionTemplateRepository
) {
    suspend operator fun invoke(template: TransactionTemplate): Resource<TransactionTemplate> {
        val cleaned = template.copy(id = "", title = template.title.trim().take(MAX_TITLE_LENGTH))
        if (cleaned.title.isEmpty()) return Resource.Error("Informe um título para o gasto comum")

        val existing = when (val current = repository.getTemplates()) {
            is Resource.Success -> current.data.orEmpty().filter { it.key == cleaned.key }
            else -> return Resource.Error(current.message ?: "Erro ao salvar gasto comum")
        }

        return when (val added = repository.addTemplate(cleaned)) {
            is Resource.Success -> {
                // O novo já está gravado: falha ao apagar o antigo só deixa um duplicado.
                existing.forEach { repository.deleteTemplate(it.id) }
                Resource.Success(cleaned.copy(id = added.data.orEmpty()))
            }

            else -> Resource.Error(added.message ?: "Erro ao salvar gasto comum")
        }
    }

    companion object {
        const val MAX_TITLE_LENGTH = 120
    }
}

class DeleteTransactionTemplateUseCase @Inject constructor(
    private val repository: TransactionTemplateRepository
) {
    suspend operator fun invoke(id: String): Resource<Unit> = repository.deleteTemplate(id)
}
