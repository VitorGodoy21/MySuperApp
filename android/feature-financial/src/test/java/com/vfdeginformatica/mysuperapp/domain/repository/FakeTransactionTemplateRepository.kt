package com.vfdeginformatica.mysuperapp.domain.repository

import com.vfdeginformatica.mysuperapp.common.Resource
import com.vfdeginformatica.mysuperapp.domain.model.TransactionTemplate

/** Fake de [TransactionTemplateRepository] em memória, com falhas configuráveis. */
class FakeTransactionTemplateRepository(
    initial: List<TransactionTemplate> = emptyList()
) : TransactionTemplateRepository {
    val stored = initial.toMutableList()
    var readFails = false
    var addFails = false
    var deleteFails = false
    private var nextId = 1

    override suspend fun getTemplates(): Resource<List<TransactionTemplate>> =
        if (readFails) Resource.Error("leitura falhou") else Resource.Success(stored.toList())

    override suspend fun addTemplate(template: TransactionTemplate): Resource<String> {
        if (addFails) return Resource.Error("gravação falhou")
        val id = "t${nextId++}"
        stored += template.copy(id = id)
        return Resource.Success(id)
    }

    override suspend fun deleteTemplate(id: String): Resource<Unit> {
        if (deleteFails) return Resource.Error("remoção falhou")
        stored.removeAll { it.id == id }
        return Resource.Success(Unit)
    }
}
