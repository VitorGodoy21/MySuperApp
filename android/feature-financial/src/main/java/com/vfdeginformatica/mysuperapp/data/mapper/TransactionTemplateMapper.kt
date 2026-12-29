package com.vfdeginformatica.mysuperapp.data.mapper

import com.vfdeginformatica.mysuperapp.data.remote.dto.TransactionTemplateDto
import com.vfdeginformatica.mysuperapp.domain.model.TransactionTemplate
import com.vfdeginformatica.mysuperapp.presentation.screen.new_transaction.contract.TransactionType

/** Tipo ausente ou desconhecido é tratado como despesa, como nas transações. */
fun TransactionTemplateDto.toModel(): TransactionTemplate = TransactionTemplate(
    id = id,
    title = title,
    type = TransactionType.entries.find { it.name == transactionType } ?: TransactionType.EXPENSE,
    categoryIds = category,
    cardId = cardId,
    paymentMethod = paymentMethod,
)

fun TransactionTemplate.toDto(): TransactionTemplateDto = TransactionTemplateDto(
    id = id,
    title = title,
    transactionType = type.name,
    category = categoryIds,
    cardId = cardId,
    paymentMethod = paymentMethod,
)
