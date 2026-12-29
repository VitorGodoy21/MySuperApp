package com.vfdeginformatica.mysuperapp.presentation.screen.new_transaction.contract

import com.vfdeginformatica.mysuperapp.domain.model.TransactionTemplate
import java.time.LocalDate

sealed interface NewTransactionEvent {
    data class TitleChanged(val title: String) : NewTransactionEvent
    data class AmountChanged(val amount: String) : NewTransactionEvent
    /** No parcelado: o valor digitado é o total da compra ou o de cada parcela. */
    data class AmountModeChanged(val mode: AmountMode) : NewTransactionEvent
    data class DescriptionChanged(val description: String) : NewTransactionEvent
    data class DateChanged(val date: LocalDate) : NewTransactionEvent
    data class DatePickerToggled(val visible: Boolean) : NewTransactionEvent
    data class CategoryToggled(val category: String) : NewTransactionEvent
    data class PaymentMethodChanged(val method: String) : NewTransactionEvent
    data class RecurringChanged(val isRecurring: Boolean) : NewTransactionEvent
    data class CardIdChanged(val cardId: String) : NewTransactionEvent
    data class InvoiceMonthChanged(val month: String) : NewTransactionEvent
    /** Atalho de parcelas (1–12, 18, 24, …): sai do modo manual. */
    data class InstallmentOptionSelected(val installments: Int) : NewTransactionEvent
    /** "Outro": abre o campo numérico de parcelas. */
    data object CustomInstallmentsSelected : NewTransactionEvent
    /** Digitação no campo manual de parcelas. */
    data class InstallmentsChanged(val installments: String) : NewTransactionEvent
    data object ReloadCards : NewTransactionEvent
    /** Gasto comum tocado: preenche título, categorias, cartão e método (tudo continua editável). */
    data class QuickEntrySelected(val template: TransactionTemplate) : NewTransactionEvent
    /** Remove um gasto comum fixado. */
    data class TemplateRemoved(val id: String) : NewTransactionEvent
    /** Marca/desmarca "salvar como gasto comum" para o próximo salvamento. */
    data class SaveAsCommonChanged(val enabled: Boolean) : NewTransactionEvent
    /** Salva e fecha a tela. */
    data object SaveClicked : NewTransactionEvent
    /** Salva e mantém a tela aberta com cartão, método e data para o próximo lançamento. */
    data object SaveAndNewClicked : NewTransactionEvent
}