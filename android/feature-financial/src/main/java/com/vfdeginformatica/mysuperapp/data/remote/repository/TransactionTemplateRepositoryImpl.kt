package com.vfdeginformatica.mysuperapp.data.remote.repository

import com.vfdeginformatica.mysuperapp.common.Resource
import com.vfdeginformatica.mysuperapp.data.mapper.toDto
import com.vfdeginformatica.mysuperapp.data.mapper.toModel
import com.vfdeginformatica.mysuperapp.data.remote.datasource.TransactionTemplateDao
import com.vfdeginformatica.mysuperapp.domain.model.TransactionTemplate
import com.vfdeginformatica.mysuperapp.domain.repository.TransactionTemplateRepository

class TransactionTemplateRepositoryImpl(
    private val dao: TransactionTemplateDao
) : TransactionTemplateRepository {

    override suspend fun getTemplates(): Resource<List<TransactionTemplate>> =
        when (val result = dao.getTemplates()) {
            is Resource.Success -> Resource.Success(result.data.orEmpty().map { it.toModel() })
            is Resource.Error -> Resource.Error(result.message ?: "Erro ao buscar gastos comuns")
            is Resource.Loading -> Resource.Loading()
        }

    override suspend fun addTemplate(template: TransactionTemplate): Resource<String> =
        dao.addTemplate(template.toDto())

    override suspend fun deleteTemplate(id: String): Resource<Unit> = dao.deleteTemplate(id)
}
