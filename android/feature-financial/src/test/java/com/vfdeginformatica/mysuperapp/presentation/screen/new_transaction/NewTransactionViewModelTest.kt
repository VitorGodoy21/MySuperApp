package com.vfdeginformatica.mysuperapp.presentation.screen.new_transaction

import androidx.lifecycle.SavedStateHandle
import com.vfdeginformatica.mysuperapp.Screen
import com.vfdeginformatica.mysuperapp.common.Resource
import com.vfdeginformatica.mysuperapp.data.local.datasource.LastTransactionChoice
import com.vfdeginformatica.mysuperapp.data.local.datasource.LastTransactionChoiceStorage
import com.vfdeginformatica.mysuperapp.data.remote.dto.CardDto
import com.vfdeginformatica.mysuperapp.data.remote.dto.TransactionDto
import com.vfdeginformatica.mysuperapp.data.remote.dto.CategoryTransactionDto
import com.vfdeginformatica.mysuperapp.domain.repository.CardRepository
import com.vfdeginformatica.mysuperapp.domain.repository.CategoryTransactionRepository
import com.vfdeginformatica.mysuperapp.domain.model.TransactionTemplate
import com.vfdeginformatica.mysuperapp.domain.repository.FakeTransactionRepository
import com.vfdeginformatica.mysuperapp.domain.repository.FakeTransactionTemplateRepository
import com.vfdeginformatica.mysuperapp.domain.use_case.financial.card.GetCardsUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.financial.transaction.DeleteTransactionTemplateUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.financial.transaction.GetCategoryHistoryUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.financial.transaction.GetTransactionTemplatesUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.financial.transaction.SaveTransactionTemplateUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.financial.transaction.NewTransactionUseCase
import com.vfdeginformatica.mysuperapp.domain.use_case.financial.transaction_category.GetTransactionsCategoriesUseCase
import com.vfdeginformatica.mysuperapp.presentation.screen.new_transaction.contract.AmountMode
import com.vfdeginformatica.mysuperapp.presentation.screen.new_transaction.contract.NewTransactionEffect
import com.vfdeginformatica.mysuperapp.presentation.screen.new_transaction.contract.NewTransactionEvent
import com.vfdeginformatica.mysuperapp.presentation.screen.new_transaction.contract.TransactionType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NewTransactionViewModelTest {
    private class Cards : CardRepository {
        override suspend fun getCards() = listOf(
            CardDto(id = "card", bank = "Banco", paymentMethods = listOf("DEBIT", "CREDIT")),
        )
        override suspend fun addCard(card: CardDto): Resource<String> = Resource.Success("card")
        override suspend fun updateCard(
            cardId: String, bank: String, paymentMethods: List<String>,
            finalCode: String, closingDay: Int, invoiceDueDate: Int,
        ): Resource<Unit> = Resource.Success(Unit)
    }

    private class Categories : CategoryTransactionRepository {
        override suspend fun getCategoriesTransaction() = listOf(
            CategoryTransactionDto(id = "expense", title = "Mercado", transactionType = "EXPENSE"),
            CategoryTransactionDto(id = "income", title = "Salário", transactionType = "INCOME"),
        )
        override suspend fun addCategory(category: CategoryTransactionDto): Resource<String> = Resource.Success("id")
        override suspend fun updateCategory(
            id: String, title: String, description: String, transactionType: String,
        ): Resource<Unit> = Resource.Success(Unit)
        override suspend fun deleteCategory(id: String): Resource<Unit> = Resource.Success(Unit)
    }

    private class Choices(initial: Map<String, LastTransactionChoice> = emptyMap()) : LastTransactionChoiceStorage {
        val saved = initial.toMutableMap()
        override suspend fun get(transactionType: String) = saved[transactionType]
        override suspend fun save(transactionType: String, choice: LastTransactionChoice) {
            saved[transactionType] = choice
        }
    }

    private fun build(
        type: TransactionType,
        repository: FakeTransactionRepository,
        choices: LastTransactionChoiceStorage = Choices(),
        templates: FakeTransactionTemplateRepository = FakeTransactionTemplateRepository(),
    ) =
        NewTransactionViewModel(
            savedStateHandle = SavedStateHandle(
                mapOf(Screen.NewTransactionScreen.TRANSACTION_TYPE to type.name),
            ),
            getCardsUseCase = GetCardsUseCase(Cards()),
            getTransactionsCategoriesUseCase = GetTransactionsCategoriesUseCase(Categories()),
            newTransactionUseCase = NewTransactionUseCase(repository),
            getCategoryHistoryUseCase = GetCategoryHistoryUseCase(repository),
            lastChoiceStorage = choices,
            getTransactionTemplatesUseCase = GetTransactionTemplatesUseCase(templates),
            saveTransactionTemplateUseCase = SaveTransactionTemplateUseCase(templates),
            deleteTransactionTemplateUseCase = DeleteTransactionTemplateUseCase(templates),
        )

    @Before fun setUp() { Dispatchers.setMain(StandardTestDispatcher()) }
    @After fun tearDown() { Dispatchers.resetMain() }

    @Test
    fun `navigation choice fixes type and matching categories through reload and save`() = runTest {
        TransactionType.entries.forEach { type ->
            val repository = FakeTransactionRepository()
            val vm = build(type, repository)
            assertEquals(type, vm.uiState.value.transactionType)
            advanceUntilIdle()
            assertEquals(listOf(type.name), vm.uiState.value.categoriesForType.map { it.transactionType })
            vm.onEvent(NewTransactionEvent.TitleChanged("Registro"))
            vm.onEvent(NewTransactionEvent.AmountChanged("1000"))
            vm.onEvent(NewTransactionEvent.CardIdChanged("card"))
            vm.onEvent(NewTransactionEvent.CategoryToggled(if (type == TransactionType.INCOME) "income" else "expense"))
            vm.onEvent(NewTransactionEvent.ReloadCards)
            advanceUntilIdle()
            assertEquals(type, vm.uiState.value.transactionType)
            assertTrue(vm.uiState.value.isSubmitEnabled)
            vm.onEvent(NewTransactionEvent.SaveClicked)
            advanceUntilIdle()
            val saved = repository.added.single()
            assertEquals(type.name, saved.transactionType)
            assertEquals(if (type == TransactionType.INCOME) "" else "DEBIT", saved.paymentMethod)
            assertEquals(listOf(if (type == TransactionType.INCOME) "income" else "expense"), saved.category)
        }
    }

    private fun creditExpense(repository: FakeTransactionRepository): NewTransactionViewModel {
        val vm = build(TransactionType.EXPENSE, repository)
        vm.onEvent(NewTransactionEvent.TitleChanged("TV"))
        vm.onEvent(NewTransactionEvent.AmountChanged("120000"))
        vm.onEvent(NewTransactionEvent.CardIdChanged("card"))
        vm.onEvent(NewTransactionEvent.PaymentMethodChanged("CREDIT"))
        return vm
    }

    @Test
    fun `custom installments within range enable submit and reach the use case`() = runTest {
        val repository = FakeTransactionRepository()
        val vm = creditExpense(repository)
        advanceUntilIdle()

        vm.onEvent(NewTransactionEvent.CustomInstallmentsSelected)
        val empty = vm.uiState.value
        assertTrue(empty.isCustomInstallments)
        assertEquals("", empty.installments)
        assertFalse(empty.isSubmitEnabled)
        assertNull(empty.installmentsError)

        vm.onEvent(NewTransactionEvent.InstallmentsChanged("a0x15"))
        assertEquals("15", vm.uiState.value.installments)
        assertTrue(vm.uiState.value.isSubmitEnabled)

        vm.onEvent(NewTransactionEvent.SaveClicked)
        advanceUntilIdle()
        assertEquals(15, repository.added.size)
        assertEquals(15, repository.added.first().installments)
    }

    @Test
    fun `custom installments out of range disable submit and expose an error`() = runTest {
        val vm = creditExpense(FakeTransactionRepository())
        advanceUntilIdle()
        vm.onEvent(NewTransactionEvent.CustomInstallmentsSelected)

        vm.onEvent(NewTransactionEvent.InstallmentsChanged("0"))
        assertEquals("", vm.uiState.value.installments)
        assertFalse(vm.uiState.value.isSubmitEnabled)

        vm.onEvent(NewTransactionEvent.InstallmentsChanged("1210"))
        assertEquals("121", vm.uiState.value.installments)
        assertFalse(vm.uiState.value.isSubmitEnabled)
        assertNotNull(vm.uiState.value.installmentsError)

        vm.onEvent(NewTransactionEvent.InstallmentsChanged("120"))
        assertTrue(vm.uiState.value.isSubmitEnabled)
        assertNull(vm.uiState.value.installmentsError)
    }

    @Test
    fun `quick option, card and payment method changes leave custom mode`() = runTest {
        val vm = creditExpense(FakeTransactionRepository())
        advanceUntilIdle()

        vm.onEvent(NewTransactionEvent.CustomInstallmentsSelected)
        vm.onEvent(NewTransactionEvent.InstallmentOptionSelected(36))
        assertFalse(vm.uiState.value.isCustomInstallments)
        assertEquals("36", vm.uiState.value.installments)

        vm.onEvent(NewTransactionEvent.CustomInstallmentsSelected)
        vm.onEvent(NewTransactionEvent.PaymentMethodChanged("CREDIT"))
        assertFalse(vm.uiState.value.isCustomInstallments)
        assertEquals("1", vm.uiState.value.installments)

        vm.onEvent(NewTransactionEvent.CustomInstallmentsSelected)
        vm.onEvent(NewTransactionEvent.CardIdChanged("card"))
        assertFalse(vm.uiState.value.isCustomInstallments)
        assertTrue(vm.uiState.value.isSubmitEnabled)
    }

    @Test
    fun `amount typed as installment saves N equal installments of that amount`() = runTest {
        val repository = FakeTransactionRepository()
        val vm = creditExpense(repository)
        advanceUntilIdle()

        vm.onEvent(NewTransactionEvent.AmountChanged("3333"))
        vm.onEvent(NewTransactionEvent.InstallmentOptionSelected(3))
        vm.onEvent(NewTransactionEvent.AmountModeChanged(AmountMode.INSTALLMENT))
        vm.onEvent(NewTransactionEvent.SaveClicked)
        advanceUntilIdle()

        assertEquals(listOf(33.33, 33.33, 33.33), repository.added.map { it.amount })
        assertEquals(listOf(1, 2, 3), repository.added.map { it.installmentNumber })
    }

    @Test
    fun `amount typed as total keeps the sum and puts the remainder in the last installment`() = runTest {
        val repository = FakeTransactionRepository()
        val vm = creditExpense(repository)
        advanceUntilIdle()

        vm.onEvent(NewTransactionEvent.AmountChanged("10000"))
        vm.onEvent(NewTransactionEvent.InstallmentOptionSelected(3))
        vm.onEvent(NewTransactionEvent.SaveClicked)
        advanceUntilIdle()

        assertEquals(listOf(33.33, 33.33, 33.34), repository.added.map { it.amount })
    }

    @Test
    fun `installment mode goes back to total when the purchase stops being in installments`() = runTest {
        val vm = creditExpense(FakeTransactionRepository())
        advanceUntilIdle()
        fun chooseInstallmentMode() {
            vm.onEvent(NewTransactionEvent.InstallmentOptionSelected(10))
            vm.onEvent(NewTransactionEvent.AmountModeChanged(AmountMode.INSTALLMENT))
            assertEquals(AmountMode.INSTALLMENT, vm.uiState.value.amountMode)
        }

        chooseInstallmentMode()
        vm.onEvent(NewTransactionEvent.InstallmentOptionSelected(1))
        assertEquals(AmountMode.TOTAL, vm.uiState.value.amountMode)

        chooseInstallmentMode()
        vm.onEvent(NewTransactionEvent.RecurringChanged(true))
        assertEquals(AmountMode.TOTAL, vm.uiState.value.amountMode)
        assertEquals("1", vm.uiState.value.installments)
        vm.onEvent(NewTransactionEvent.RecurringChanged(false))

        chooseInstallmentMode()
        vm.onEvent(NewTransactionEvent.PaymentMethodChanged("DEBIT"))
        assertEquals(AmountMode.TOTAL, vm.uiState.value.amountMode)

        // Digitar em "Outro" não desfaz a escolha enquanto o campo está vazio
        vm.onEvent(NewTransactionEvent.PaymentMethodChanged("CREDIT"))
        chooseInstallmentMode()
        vm.onEvent(NewTransactionEvent.CustomInstallmentsSelected)
        vm.onEvent(NewTransactionEvent.InstallmentsChanged("15"))
        assertEquals(AmountMode.INSTALLMENT, vm.uiState.value.amountMode)
    }

    @Test
    fun `opens with the last card and method used and stores them after saving`() = runTest {
        val choices = Choices(mapOf("EXPENSE" to LastTransactionChoice("card", "CREDIT")))
        val repository = FakeTransactionRepository()
        val vm = build(TransactionType.EXPENSE, repository, choices)
        advanceUntilIdle()

        assertEquals("card", vm.uiState.value.cardId)
        assertEquals("CREDIT", vm.uiState.value.paymentMethod)
        assertEquals("1", vm.uiState.value.installments)

        vm.onEvent(NewTransactionEvent.PaymentMethodChanged("DEBIT"))
        vm.onEvent(NewTransactionEvent.TitleChanged("Padaria"))
        vm.onEvent(NewTransactionEvent.AmountChanged("900"))
        vm.onEvent(NewTransactionEvent.SaveClicked)
        advanceUntilIdle()

        assertEquals(LastTransactionChoice("card", "DEBIT"), choices.saved["EXPENSE"])
        assertNull(choices.saved["INCOME"])
    }

    @Test
    fun `a remembered card that no longer exists or a method it lost is not applied`() = runTest {
        val gone = build(
            TransactionType.EXPENSE, FakeTransactionRepository(),
            Choices(mapOf("EXPENSE" to LastTransactionChoice("removed", "CREDIT")))
        )
        val lostMethod = build(
            TransactionType.EXPENSE, FakeTransactionRepository(),
            Choices(mapOf("EXPENSE" to LastTransactionChoice("card", "PIX")))
        )
        advanceUntilIdle()

        assertEquals("", gone.uiState.value.cardId)
        assertEquals("card", lostMethod.uiState.value.cardId)
        assertEquals("DEBIT", lostMethod.uiState.value.paymentMethod)
    }

    @Test
    fun `the remembered choice never replaces a card picked while loading`() = runTest {
        val vm = build(
            TransactionType.INCOME, FakeTransactionRepository(),
            Choices(mapOf("INCOME" to LastTransactionChoice("card", "")))
        )
        vm.onEvent(NewTransactionEvent.CardIdChanged("other"))
        advanceUntilIdle()

        assertEquals("other", vm.uiState.value.cardId)
    }

    @Test
    fun `save closes the screen and save and new keeps card, method and date`() = runTest {
        val repository = FakeTransactionRepository()
        val vm = creditExpense(repository)
        advanceUntilIdle()
        val effects = mutableListOf<NewTransactionEffect>()
        val job = launch { vm.effect.collect { effects += it } }
        val date = java.time.LocalDate.of(2026, 11, 3)
        vm.onEvent(NewTransactionEvent.DateChanged(date))
        vm.onEvent(NewTransactionEvent.InstallmentOptionSelected(4))
        vm.onEvent(NewTransactionEvent.AmountModeChanged(AmountMode.INSTALLMENT))
        vm.onEvent(NewTransactionEvent.CategoryToggled("expense"))
        vm.onEvent(NewTransactionEvent.DescriptionChanged("nota"))

        vm.onEvent(NewTransactionEvent.SaveAndNewClicked)
        advanceUntilIdle()

        val state = vm.uiState.value
        assertEquals(4, repository.added.size)
        assertEquals(listOf("card", "CREDIT", date), listOf(state.cardId, state.paymentMethod, state.date))
        assertEquals(listOf("", "", "", "1"), listOf(state.title, state.amount, state.description, state.installments))
        assertTrue(state.selectedCategories.isEmpty())
        assertEquals(AmountMode.TOTAL, state.amountMode)
        assertFalse(state.isSubmitEnabled)
        assertFalse(state.isLoading)
        assertTrue(effects.none { it is NewTransactionEffect.TransactionSaved })

        vm.onEvent(NewTransactionEvent.TitleChanged("Outro"))
        vm.onEvent(NewTransactionEvent.AmountChanged("500"))
        vm.onEvent(NewTransactionEvent.SaveClicked)
        advanceUntilIdle()

        assertEquals(5, repository.added.size)
        assertEquals(NewTransactionEffect.TransactionSaved, effects.last())
        job.cancel()
    }

    @Test
    fun `a failed save keeps the form and does not close or remember`() = runTest {
        val repository = FakeTransactionRepository().apply { writeResult = Resource.Error("falhou") }
        val choices = Choices()
        val vm = build(TransactionType.EXPENSE, repository, choices)
        advanceUntilIdle()
        val effects = mutableListOf<NewTransactionEffect>()
        val job = launch { vm.effect.collect { effects += it } }
        vm.onEvent(NewTransactionEvent.CardIdChanged("card"))
        vm.onEvent(NewTransactionEvent.TitleChanged("TV"))
        vm.onEvent(NewTransactionEvent.AmountChanged("1000"))

        vm.onEvent(NewTransactionEvent.SaveAndNewClicked)
        advanceUntilIdle()

        assertEquals("TV", vm.uiState.value.title)
        assertFalse(vm.uiState.value.isLoading)
        assertTrue(choices.saved.isEmpty())
        assertEquals(listOf<NewTransactionEffect>(NewTransactionEffect.ShowToast("falhou")), effects)
        job.cancel()
    }

    @Test
    fun `title suggests the category of a previous entry and it is only applied on tap`() = runTest {
        val repository = FakeTransactionRepository().apply {
            monthTransactions = listOf(
                TransactionDto(title = "Pão de Açúcar", transactionType = "EXPENSE", category = listOf("expense")),
                TransactionDto(title = "Freela", transactionType = "INCOME", category = listOf("income")),
            )
        }
        val vm = build(TransactionType.EXPENSE, repository)
        advanceUntilIdle()

        vm.onEvent(NewTransactionEvent.TitleChanged("pao de acucar"))
        assertEquals(listOf("expense"), vm.uiState.value.pendingSuggestions.map { it.id })
        assertTrue(vm.uiState.value.selectedCategories.isEmpty())

        vm.onEvent(NewTransactionEvent.CategoryToggled("expense"))
        assertTrue(vm.uiState.value.pendingSuggestions.isEmpty())
        assertEquals(listOf("expense"), vm.uiState.value.selectedCategories.map { it.id })

        vm.onEvent(NewTransactionEvent.TitleChanged("freela"))
        assertTrue(vm.uiState.value.suggestedCategories.isEmpty())
    }

    private val pinnedMarket = TransactionTemplate(
        id = "t0", title = "Mercado", type = TransactionType.EXPENSE,
        categoryIds = listOf("expense", "deleted"), cardId = "card", paymentMethod = "CREDIT",
    )

    @Test
    fun `common expenses list pinned first then repeated one-off purchases from history`() = runTest {
        val repository = FakeTransactionRepository().apply {
            monthTransactions = listOf(
                TransactionDto(title = "Uber", transactionType = "EXPENSE", paymentMethod = "DEBIT", cardId = "card"),
                TransactionDto(title = "uber", transactionType = "EXPENSE", paymentMethod = "DEBIT", cardId = "card"),
                TransactionDto(title = "Mercado", transactionType = "EXPENSE"),
                TransactionDto(title = "Mercado", transactionType = "EXPENSE"),
                TransactionDto(title = "TV", transactionType = "EXPENSE", installmentGroupId = "g", installments = 10),
                TransactionDto(title = "TV", transactionType = "EXPENSE", installmentGroupId = "g", installments = 10),
            )
        }
        val vm = build(TransactionType.EXPENSE, repository, templates = FakeTransactionTemplateRepository(listOf(pinnedMarket)))
        advanceUntilIdle()

        assertEquals(listOf("Mercado" to true, "Uber" to false), vm.uiState.value.quickEntries.map { it.title.replaceFirstChar(Char::uppercase) to it.isPinned })
    }

    @Test
    fun `selecting a common expense fills title, categories, card and method and stays editable`() = runTest {
        val vm = build(TransactionType.EXPENSE, FakeTransactionRepository(), templates = FakeTransactionTemplateRepository(listOf(pinnedMarket)))
        advanceUntilIdle()
        vm.onEvent(NewTransactionEvent.AmountChanged("4500"))

        vm.onEvent(NewTransactionEvent.QuickEntrySelected(pinnedMarket))

        val state = vm.uiState.value
        assertEquals("Mercado", state.title)
        assertEquals(listOf("expense"), state.selectedCategories.map { it.id })
        assertEquals(listOf("card", "CREDIT", "1"), listOf(state.cardId, state.paymentMethod, state.installments))
        assertEquals("4500", state.amount)
        assertTrue(state.isSubmitEnabled)

        vm.onEvent(NewTransactionEvent.TitleChanged("Mercado do mês"))
        vm.onEvent(NewTransactionEvent.PaymentMethodChanged("DEBIT"))
        vm.onEvent(NewTransactionEvent.CategoryToggled("expense"))
        assertEquals(listOf("Mercado do mês", "DEBIT"), listOf(vm.uiState.value.title, vm.uiState.value.paymentMethod))
        assertTrue(vm.uiState.value.selectedCategories.isEmpty())
    }

    @Test
    fun `a common expense whose card was removed keeps the card already chosen`() = runTest {
        val vm = build(TransactionType.EXPENSE, FakeTransactionRepository())
        advanceUntilIdle()
        vm.onEvent(NewTransactionEvent.CardIdChanged("card"))

        vm.onEvent(NewTransactionEvent.QuickEntrySelected(pinnedMarket.copy(cardId = "removed", paymentMethod = "CREDIT")))

        assertEquals(listOf("Mercado", "card", "DEBIT"), vm.uiState.value.let { listOf(it.title, it.cardId, it.paymentMethod) })
    }

    @Test
    fun `saving with the option checked pins the entry once and the option is offered only when it makes sense`() = runTest {
        val templates = FakeTransactionTemplateRepository()
        val vm = build(TransactionType.EXPENSE, FakeTransactionRepository(), templates = templates)
        advanceUntilIdle()
        assertFalse(vm.uiState.value.canSaveAsCommon)
        vm.onEvent(NewTransactionEvent.CardIdChanged("card"))
        vm.onEvent(NewTransactionEvent.TitleChanged("Rolê"))
        vm.onEvent(NewTransactionEvent.AmountChanged("8000"))
        vm.onEvent(NewTransactionEvent.CategoryToggled("expense"))
        assertTrue(vm.uiState.value.canSaveAsCommon)
        vm.onEvent(NewTransactionEvent.SaveAsCommonChanged(true))

        vm.onEvent(NewTransactionEvent.SaveAndNewClicked)
        advanceUntilIdle()

        val pinned = templates.stored.single()
        assertEquals(
            TransactionTemplate(pinned.id, "Rolê", TransactionType.EXPENSE, listOf("expense"), "card", "DEBIT"),
            pinned
        )
        assertEquals(listOf(pinned), vm.uiState.value.pinnedTemplates)
        assertFalse(vm.uiState.value.saveAsCommon)

        // Mesmo título (sem acento) já está fixado: a opção some e nada é duplicado
        vm.onEvent(NewTransactionEvent.TitleChanged("role"))
        assertFalse(vm.uiState.value.canSaveAsCommon)
        vm.onEvent(NewTransactionEvent.AmountChanged("100"))
        vm.onEvent(NewTransactionEvent.SaveAsCommonChanged(true))
        vm.onEvent(NewTransactionEvent.SaveAndNewClicked)
        advanceUntilIdle()
        assertEquals(1, templates.stored.size)
    }

    @Test
    fun `nothing is pinned when the option is off, the entry is recurring or the save fails`() = runTest {
        val templates = FakeTransactionTemplateRepository()
        val repository = FakeTransactionRepository()
        val vm = build(TransactionType.EXPENSE, repository, templates = templates)
        advanceUntilIdle()
        fun fill() {
            vm.onEvent(NewTransactionEvent.CardIdChanged("card"))
            vm.onEvent(NewTransactionEvent.TitleChanged("Academia"))
            vm.onEvent(NewTransactionEvent.AmountChanged("9900"))
        }

        fill()
        vm.onEvent(NewTransactionEvent.SaveAndNewClicked)
        advanceUntilIdle()

        fill()
        vm.onEvent(NewTransactionEvent.SaveAsCommonChanged(true))
        vm.onEvent(NewTransactionEvent.RecurringChanged(true))
        assertFalse(vm.uiState.value.canSaveAsCommon)
        vm.onEvent(NewTransactionEvent.SaveAndNewClicked)
        advanceUntilIdle()

        repository.writeResult = Resource.Error("falhou")
        fill()
        vm.onEvent(NewTransactionEvent.SaveAsCommonChanged(true))
        vm.onEvent(NewTransactionEvent.SaveAndNewClicked)
        advanceUntilIdle()

        // O fake registra as três tentativas, inclusive a que falhou
        assertEquals(3, repository.added.size)
        assertTrue(templates.stored.isEmpty())
    }

    @Test
    fun `a failure to pin still saves the entry and warns`() = runTest {
        val templates = FakeTransactionTemplateRepository().apply { addFails = true }
        val repository = FakeTransactionRepository()
        val vm = build(TransactionType.EXPENSE, repository, templates = templates)
        advanceUntilIdle()
        val effects = mutableListOf<NewTransactionEffect>()
        val job = launch { vm.effect.collect { effects += it } }
        vm.onEvent(NewTransactionEvent.CardIdChanged("card"))
        vm.onEvent(NewTransactionEvent.TitleChanged("Padaria"))
        vm.onEvent(NewTransactionEvent.AmountChanged("700"))
        vm.onEvent(NewTransactionEvent.SaveAsCommonChanged(true))

        vm.onEvent(NewTransactionEvent.SaveClicked)
        advanceUntilIdle()

        assertEquals(1, repository.added.size)
        assertTrue(effects.first() is NewTransactionEffect.ShowToast)
        assertEquals(NewTransactionEffect.TransactionSaved, effects.last())
        job.cancel()
    }

    @Test
    fun `removing a pinned common expense deletes it, and a failure keeps it`() = runTest {
        val templates = FakeTransactionTemplateRepository(listOf(pinnedMarket))
        val vm = build(TransactionType.EXPENSE, FakeTransactionRepository(), templates = templates)
        advanceUntilIdle()

        templates.deleteFails = true
        vm.onEvent(NewTransactionEvent.TemplateRemoved("t0"))
        advanceUntilIdle()
        assertEquals(listOf(pinnedMarket), vm.uiState.value.pinnedTemplates)

        templates.deleteFails = false
        vm.onEvent(NewTransactionEvent.TemplateRemoved("t0"))
        advanceUntilIdle()
        assertTrue(vm.uiState.value.pinnedTemplates.isEmpty())
        assertTrue(templates.stored.isEmpty())
    }

    @Test
    fun `an entry just saved is suggested for the next one`() = runTest {
        val repository = FakeTransactionRepository()
        val vm = build(TransactionType.EXPENSE, repository)
        advanceUntilIdle()
        vm.onEvent(NewTransactionEvent.CardIdChanged("card"))
        vm.onEvent(NewTransactionEvent.TitleChanged("Farmácia"))
        vm.onEvent(NewTransactionEvent.AmountChanged("2500"))
        vm.onEvent(NewTransactionEvent.CategoryToggled("expense"))
        vm.onEvent(NewTransactionEvent.SaveAndNewClicked)
        advanceUntilIdle()

        vm.onEvent(NewTransactionEvent.TitleChanged("farm"))

        assertEquals(listOf("expense"), vm.uiState.value.pendingSuggestions.map { it.id })
    }
}
