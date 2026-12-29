package com.vfdeginformatica.mysuperapp.domain.repository

import com.vfdeginformatica.mysuperapp.common.Resource
import com.vfdeginformatica.mysuperapp.domain.model.TransactionTemplate

/** Gastos/receitas comuns fixados pelo usuário (`transaction_templates`, por conta). */
interface TransactionTemplateRepository {
    suspend fun getTemplates(): Resource<List<TransactionTemplate>>

    /** Devolve o id do documento criado. */
    suspend fun addTemplate(template: TransactionTemplate): Resource<String>
    suspend fun deleteTemplate(id: String): Resource<Unit>
}
