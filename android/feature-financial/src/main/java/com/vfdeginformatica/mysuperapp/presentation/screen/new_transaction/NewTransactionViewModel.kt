package com.vfdeginformatica.mysuperapp.presentation.screen.new_transaction

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.vfdeginformatica.mysuperapp.Screen
import com.vfdeginformatica.mysuperapp.common.Resource
import com.vfdeginformatica.mysuperapp.data.local.datasource.LastTransactionChoice
import com.vfdeginformatica.mysuperapp.data.local.datasource.LastTransactionChoiceStorage
import com.vfdeginformatica.mysuperapp.data.remote.dto.CardDto
import com.vfdeginformatica.mysuperapp.data.remote.dto.CategoryTransactionDto
import com.vfdeginformatica.mysuperapp.domain.model.CategoryHistoryEntry
import com.vfdeginformatica.mysuperapp.domain.model.CategorySuggester
import com.vfdeginformatica.mysuperapp.domain.model.TransactionTemplate
import com.vfdeginformatica.mysuperapp.domain.model.TransactionTemplateSuggester
import com.vfdeginformatica.mysuperapp.domain.use_case.financial.card.GetCardsUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.financial.transaction.DeleteTransactionTemplateUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.financial.transaction.GetCategoryHistoryUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.financial.transaction.GetTransactionTemplatesUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.financial.transaction.SaveTransactionTemplateUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.financial.transaction.NewTransactionUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.financial.transaction_category.GetTransactionsCategoriesUseCase
import com.vfdeginformatica.mysuperapp.presentation.common.toTransactionTimestamp
import com.vfdeginformatica.mysuperapp.presentation.screen.new_transaction.contract.AmountMode
import com.vfdeginformatica.mysuperapp.presentation.screen.new_transaction.contract.NewTransactionEffect
import com.vfdeginformatica.mysuperapp.presentation.screen.new_transaction.contract.NewTransactionEvent
import com.vfdeginformatica.mysuperapp.presentation.screen.new_transaction.contract.NewTransactionUiState
import com.vfdeginformatica.mysuperapp.presentation.screen.new_transaction.contract.TransactionType
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

@HiltViewModel
class NewTransactionViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val getCardsUseCase: GetCardsUseCase,
    private val getTransactionsCategoriesUseCase: GetTransactionsCategoriesUseCase,
    private val newTransactionUseCase: NewTransactionUseCase,
    private val getCategoryHistoryUseCase: GetCategoryHistoryUseCase,
    private val lastChoiceStorage: LastTransactionChoiceStorage,
    private val getTransactionTemplatesUseCase: GetTransactionTemplatesUseCase,
    private val saveTransactionTemplateUseCase: SaveTransactionTemplateUseCase,
    private val deleteTransactionTemplateUseCase: DeleteTransactionTemplateUseCase,
) : ViewModel() {

    private val transactionType = TransactionType.valueOf(
        checkNotNull(savedStateHandle.get<String>(Screen.NewTransactionScreen.TRANSACTION_TYPE)) {
            "Tipo de transação não informado"
        }
    )
    private val _uiState = MutableStateFlow(NewTransactionUiState(transactionType = transactionType))
    val uiState: StateFlow<NewTransactionUiState> = _uiState

    private val _effect = MutableSharedFlow<NewTransactionEffect>()
    val effect: SharedFlow<NewTransactionEffect> = _effect

    // Lançamentos anteriores usados para sugerir categorias pelo título
    private var categoryHistory: List<CategoryHistoryEntry> = emptyList()

    // A última escolha só é aplicada uma vez, na primeira carga de cartões
    private var lastChoiceApplied = false

    init {
        loadCards()
        loadCategories()
        loadCategoryHistory()
        loadTemplates()
    }

    private fun loadTemplates() {
        viewModelScope.launch {
            val templates = runCatching { getTransactionTemplatesUseCase(transactionType) }
                .getOrDefault(emptyList())
            _uiState.update { it.copy(pinnedTemplates = templates) }
            updateForm()
        }
    }

    private fun loadCategoryHistory() {
        viewModelScope.launch {
            categoryHistory = runCatching { getCategoryHistoryUseCase() }.getOrDefault(emptyList())
            updateForm()
        }
    }

    private fun loadCategories() {
        viewModelScope.launch {
            getTransactionsCategoriesUseCase().collect { result ->
                when (result) {
                    is Resource.Success -> {
                        updateForm(
                            availableCategories = result.data,
                            isLoadingCategories = false
                        )
                    }

                    is Resource.Error -> {
                        _uiState.update {
                            it.copy(
                                isLoadingCategories = false,
                                errorMessage = result.message
                            )
                        }
                        _effect.emit(
                            NewTransactionEffect.ShowToast(
                                result.message ?: "Erro ao carregar categorias"
                            )
                        )
                    }

                    is Resource.Loading -> {
                        _uiState.update { it.copy(isLoadingCategories = true) }
                    }
                }
            }
        }
    }

    private fun loadCards() {
        viewModelScope.launch {
            getCardsUseCase().collect { result ->
                when (result) {
                    is Resource.Success -> {
                        updateForm(
                            availableCards = result.data,
                            isLoadingCards = false
                        )
                        applyLastChoice()
                    }

                    is Resource.Error -> {
                        _uiState.update {
                            it.copy(
                                isLoadingCards = false,
                                errorMessage = result.message
                            )
                        }
                        _effect.emit(
                            NewTransactionEffect.ShowToast(
                                result.message ?: "Erro ao carregar cartões"
                            )
                        )
                    }

                    is Resource.Loading -> {
                        _uiState.update { it.copy(isLoadingCards = true) }
                    }

                }
            }
        }
    }

    /** Abre com o último cartão/método usados, se o cartão ainda existir e nada foi escolhido. */
    private suspend fun applyLastChoice() {
        if (lastChoiceApplied) return
        lastChoiceApplied = true

        val choice = runCatching { lastChoiceStorage.get(transactionType.name) }.getOrNull() ?: return
        val state = _uiState.value
        if (state.cardId.isNotBlank() || state.availableCards?.none { it.id == choice.cardId } != false) return
        selectCard(choice.cardId, preferredMethod = choice.paymentMethod)
    }

    private fun selectCard(cardId: String, preferredMethod: String? = null) {
        if (transactionType == TransactionType.INCOME) {
            // Receita: só o cartão de destino importa, sem método de pagamento
            updateForm(cardId = cardId, paymentMethod = "", installments = "")
            return
        }

        val methods = _uiState.value.availableCards?.find { it.id == cardId }?.paymentMethods ?: emptyList()
        val method = when {
            preferredMethod != null && preferredMethod in methods -> preferredMethod
            methods.size == 1 -> methods.first()
            methods.contains("DEBIT") -> "DEBIT"
            methods.isNotEmpty() -> methods.first()
            else -> ""
        }

        updateForm(
            cardId = cardId,
            paymentMethod = method,
            installments = if (method == "CREDIT") "1" else "",
            customInstallments = false,
            recurring = false
        )
    }

    fun onEvent(event: NewTransactionEvent) {
        when (event) {
            is NewTransactionEvent.AmountChanged -> updateForm(
                // Máscara de centavos: só dígitos, sem zeros à esquerda, até 12 dígitos
                amount = event.amount.filter { it.isDigit() }.trimStart('0').take(12)
            )

            is NewTransactionEvent.AmountModeChanged -> updateForm(amountMode = event.mode)
            is NewTransactionEvent.CardIdChanged -> selectCard(event.cardId)

            is NewTransactionEvent.CategoryToggled -> {
                val currentCategories = _uiState.value.selectedCategories
                val categoryToToggle =
                    _uiState.value.availableCategories?.find { it.id == event.category }

                categoryToToggle?.let { category ->
                    val newCategories = if (currentCategories.any { it.id == category.id }) {
                        currentCategories.filter { it.id != category.id }
                    } else {
                        currentCategories + category
                    }
                    updateForm(selectedCategories = newCategories)
                }
            }

            is NewTransactionEvent.DateChanged -> {
                updateForm(date = event.date)
                _uiState.update { it.copy(showDatePicker = false) }
            }

            is NewTransactionEvent.DatePickerToggled ->
                _uiState.update { it.copy(showDatePicker = event.visible) }

            is NewTransactionEvent.DescriptionChanged -> updateForm(description = event.description)
            is NewTransactionEvent.InvoiceMonthChanged -> updateForm(invoiceMonth = event.month)
            is NewTransactionEvent.PaymentMethodChanged -> {
                updateForm(
                    paymentMethod = event.method,
                    installments = if (event.method == "CREDIT") "1" else "",
                    customInstallments = false,
                    // Recorrência não deve vazar entre CREDIT/DEBIT
                    recurring = false
                )
            }

            is NewTransactionEvent.RecurringChanged -> {
                if (_uiState.value.isCredit) {
                    // Recorrente no crédito não é parcelado
                    updateForm(recurring = event.isRecurring, installments = "1", customInstallments = false)
                } else {
                    updateForm(recurring = event.isRecurring)
                }
            }

            NewTransactionEvent.SaveClicked -> submit(keepOpen = false)
            NewTransactionEvent.SaveAndNewClicked -> submit(keepOpen = true)
            is NewTransactionEvent.TitleChanged -> updateForm(title = event.title)
            is NewTransactionEvent.InstallmentOptionSelected -> updateForm(
                installments = event.installments.toString(),
                customInstallments = false,
                recurring = false
            )

            NewTransactionEvent.CustomInstallmentsSelected -> updateForm(
                installments = "",
                customInstallments = true,
                recurring = false
            )

            is NewTransactionEvent.InstallmentsChanged -> updateForm(
                // Só dígitos, sem zeros à esquerda, até 3 dígitos (máximo 120 parcelas)
                installments = event.installments.filter { it.isDigit() }.trimStart('0').take(3)
            )

            NewTransactionEvent.ReloadCards -> loadCards()
            is NewTransactionEvent.QuickEntrySelected -> applyTemplate(event.template)
            is NewTransactionEvent.TemplateRemoved -> removeTemplate(event.id)
            is NewTransactionEvent.SaveAsCommonChanged ->
                _uiState.update { it.copy(saveAsCommon = event.enabled) }
        }
    }

    /** Preenche o formulário com o gasto comum; cartão que não existe mais é ignorado. */
    private fun applyTemplate(template: TransactionTemplate) {
        val state = _uiState.value
        updateForm(
            title = template.title,
            selectedCategories = state.categoriesForType.filter { it.id in template.categoryIds },
        )
        if (state.availableCards?.any { it.id == template.cardId } == true) {
            selectCard(template.cardId, preferredMethod = template.paymentMethod)
        }
    }

    private fun removeTemplate(id: String) {
        viewModelScope.launch {
            when (val result = deleteTransactionTemplateUseCase(id)) {
                is Resource.Success -> {
                    _uiState.update { state ->
                        state.copy(pinnedTemplates = state.pinnedTemplates.filterNot { it.id == id })
                    }
                    updateForm()
                }

                else -> _effect.emit(
                    NewTransactionEffect.ShowToast(result.message ?: "Erro ao remover gasto comum")
                )
            }
        }
    }

    /** Fixa o lançamento salvo como gasto comum; falha aqui não desfaz o lançamento. */
    private suspend fun pinAsCommon(saved: NewTransactionUiState) {
        val template = TransactionTemplate(
            title = saved.title,
            type = saved.transactionType,
            categoryIds = saved.selectedCategories.map { it.id },
            cardId = saved.cardId,
            paymentMethod = saved.paymentMethod,
        )
        when (val result = saveTransactionTemplateUseCase(template)) {
            is Resource.Success -> result.data?.let { pinned ->
                _uiState.update { state ->
                    state.copy(
                        pinnedTemplates = (state.pinnedTemplates.filterNot { it.key == pinned.key } + pinned)
                            .sortedBy { it.title.lowercase() }
                    )
                }
            }

            else -> _effect.emit(
                NewTransactionEffect.ShowToast(
                    "Lançamento salvo, mas não foi possível criar o gasto comum"
                )
            )
        }
    }

    private fun updateForm(
        amount: String? = null,
        amountMode: AmountMode? = null,
        cardId: String? = null,
        selectedCategories: List<CategoryTransactionDto>? = null,
        date: LocalDate? = null,
        description: String? = null,
        invoiceMonth: String? = null,
        paymentMethod: String? = null,
        recurring: Boolean? = null,
        title: String? = null,
        installments: String? = null,
        customInstallments: Boolean? = null,
        availableCards: List<CardDto>? = null,
        availableCategories: List<CategoryTransactionDto>? = null,
        isLoadingCards: Boolean? = null,
        isLoadingCategories: Boolean? = null
    ) {

        _uiState.update { old ->
            val merged = old.copy(
                amount = amount ?: old.amount,
                amountMode = amountMode ?: old.amountMode,
                cardId = cardId ?: old.cardId,
                selectedCategories = selectedCategories ?: old.selectedCategories,
                date = date ?: old.date,
                description = description ?: old.description,
                invoiceMonth = invoiceMonth ?: old.invoiceMonth,
                paymentMethod = paymentMethod ?: old.paymentMethod,
                isRecurring = recurring ?: old.isRecurring,
                title = title ?: old.title,
                installments = installments ?: old.installments,
                isCustomInstallments = customInstallments ?: old.isCustomInstallments,
                availableCards = availableCards ?: old.availableCards,
                isLoadingCards = isLoadingCards ?: old.isLoadingCards,
                availableCategories = availableCategories ?: old.availableCategories,
                isLoadingCategories = isLoadingCategories ?: old.isLoadingCategories
            )

            // "Valor da parcela" só existe no parcelado: fora dele o valor volta a ser o total.
            // Parcelas em branco (digitando em "Outro") ainda não decidem nada.
            val leftInstallments = !merged.isCredit || merged.isRecurring || merged.installmentsValue == 1
            val new = merged.copy(
                amountMode = if (leftInstallments) AmountMode.TOTAL else merged.amountMode,
                suggestedCategories = suggestCategories(merged),
                suggestedTemplates = TransactionTemplateSuggester.suggest(
                    history = categoryHistory,
                    type = merged.transactionType,
                    pinned = merged.pinnedTemplates,
                ),
            )

            val isPaymentMethodValid =
                new.transactionType != TransactionType.EXPENSE || new.paymentMethod.isNotBlank()
            val isInstallmentsValid = !new.isCredit || new.isRecurring || new.installmentsValue != null

            new.copy(
                isSubmitEnabled = new.title.isNotBlank() &&
                        new.amountValue > 0.0 &&
                        new.cardId.isNotBlank() && isPaymentMethodValid && isInstallmentsValid
            )
        }
    }

    private fun suggestCategories(state: NewTransactionUiState): List<CategoryTransactionDto> {
        val categories = state.categoriesForType
        val ids = CategorySuggester.suggest(
            title = state.title,
            transactionType = state.transactionType.name,
            history = categoryHistory,
            validCategoryIds = categories.map { it.id }.toSet(),
        )
        return ids.mapNotNull { id -> categories.find { it.id == id } }
    }

    private fun submit(keepOpen: Boolean) {
        val state = _uiState.value
        if (!state.isSubmitEnabled || state.isLoading) return

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }

            newTransactionUseCase(
                title = state.title,
                description = state.description,
                transactionType = state.transactionType.name,
                paymentMethod = state.paymentMethod,
                amount = state.amountValue,
                isRecurring = state.isRecurring,
                transactionDate = state.date.toTransactionTimestamp(),
                category = state.selectedCategories.map { it.id },
                status = "pending",
                cardId = state.cardId,
                installments = if (state.isCredit && !state.isRecurring) state.installmentsValue else null,
                closingDay = state.selectedCard?.closingDay ?: 0
            ).collect { result ->
                when (result) {
                    is Resource.Success -> onSaved(state, keepOpen)

                    is Resource.Error -> {
                        _uiState.update { it.copy(isLoading = false) }
                        _effect.emit(
                            NewTransactionEffect.ShowToast(
                                result.message ?: "Erro ao salvar transação"
                            )
                        )
                    }

                    is Resource.Loading<*> -> {
                        _uiState.update { it.copy(isLoading = true) }
                    }
                }
            }
        }
    }

    private suspend fun onSaved(saved: NewTransactionUiState, keepOpen: Boolean) {
        runCatching {
            lastChoiceStorage.save(
                saved.transactionType.name,
                LastTransactionChoice(saved.cardId, saved.paymentMethod)
            )
        }
        // O que acabou de ser lançado já vale como sugestão para o próximo
        categoryHistory = categoryHistory + CategoryHistoryEntry(
            title = saved.title,
            transactionType = saved.transactionType.name,
            categoryIds = saved.selectedCategories.map { it.id },
            dateSeconds = Long.MAX_VALUE,
            cardId = saved.cardId,
            paymentMethod = saved.paymentMethod,
            isOneOff = !saved.isRecurring && !saved.isInstallmentPurchase,
        )
        if (saved.saveAsCommon && saved.canSaveAsCommon) pinAsCommon(saved)
        _uiState.update { it.copy(isLoading = false, saveAsCommon = false) }

        if (keepOpen) {
            // Mantém cartão, método e data; limpa o que muda de um lançamento para outro
            updateForm(
                amount = "",
                title = "",
                description = "",
                selectedCategories = emptyList(),
                installments = if (saved.isCredit) "1" else "",
                customInstallments = false,
                recurring = false,
            )
            _effect.emit(NewTransactionEffect.ShowToast("Lançamento salvo. Pode lançar o próximo."))
        } else {
            _effect.emit(NewTransactionEffect.TransactionSaved)
        }
    }
}
