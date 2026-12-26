package com.vfdeginformatica.mysuperapp.data.local.datasource

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.flow.first

/** Último cartão e método usados em um lançamento; a tela já abre com eles. */
data class LastTransactionChoice(
    val cardId: String,
    /** `CREDIT`/`DEBIT` nos gastos; vazio nas receitas. */
    val paymentMethod: String,
)

/** Guarda a última escolha por conta e por tipo de lançamento (`EXPENSE`/`INCOME`). */
interface LastTransactionChoiceStorage {
    suspend fun get(transactionType: String): LastTransactionChoice?
    suspend fun save(transactionType: String, choice: LastTransactionChoice)
}

private val Context.lastTransactionChoiceDataStore by preferencesDataStore(name = "last_transaction_choice")

class LastTransactionChoiceStorageImpl(
    private val context: Context,
    private val auth: FirebaseAuth,
) : LastTransactionChoiceStorage {

    // Chaves prefixadas pelo uid para que a escolha de uma conta não apareça em outra.
    private fun key(uid: String, transactionType: String, name: String) =
        stringPreferencesKey("${uid}_${transactionType}_$name")

    override suspend fun get(transactionType: String): LastTransactionChoice? {
        val uid = auth.currentUser?.uid ?: return null
        val preferences = context.lastTransactionChoiceDataStore.data.first()
        val cardId = preferences[key(uid, transactionType, "cardId")]?.takeIf { it.isNotBlank() } ?: return null
        return LastTransactionChoice(cardId, preferences[key(uid, transactionType, "paymentMethod")].orEmpty())
    }

    override suspend fun save(transactionType: String, choice: LastTransactionChoice) {
        val uid = auth.currentUser?.uid ?: return
        context.lastTransactionChoiceDataStore.edit { preferences ->
            preferences[key(uid, transactionType, "cardId")] = choice.cardId
            preferences[key(uid, transactionType, "paymentMethod")] = choice.paymentMethod
        }
    }
}
