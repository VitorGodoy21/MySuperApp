package com.vfdeginformatica.mysuperapp.data.remote.dto

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

/** Documento de `transaction_templates`: gasto/receita comum fixado pelo usuário. */
@IgnoreExtraProperties
data class TransactionTemplateDto(
    @DocumentId var id: String = "",
    // Dono do documento (uid do Firebase Auth); preenchido pelo DAO
    var userId: String = "",
    var title: String = "",
    var transactionType: String = "EXPENSE",
    var category: List<String> = emptyList(),
    var cardId: String = "",
    var paymentMethod: String = "",
    @ServerTimestamp var createdAt: Timestamp? = null,
)
