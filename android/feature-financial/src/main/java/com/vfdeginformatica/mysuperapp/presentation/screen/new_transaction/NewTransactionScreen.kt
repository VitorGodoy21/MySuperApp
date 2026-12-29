package com.vfdeginformatica.mysuperapp.presentation.screen.new_transaction

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.vfdeginformatica.mysuperapp.data.remote.dto.CardDto
import com.vfdeginformatica.mysuperapp.domain.model.TransactionTemplate
import com.vfdeginformatica.mysuperapp.presentation.common.CurrencyVisualTransformation
import com.vfdeginformatica.mysuperapp.presentation.common.DateField
import com.vfdeginformatica.mysuperapp.presentation.common.FinancialDatePickerDialog
import com.vfdeginformatica.mysuperapp.presentation.screen.new_transaction.contract.AmountMode
import com.vfdeginformatica.mysuperapp.presentation.screen.new_transaction.contract.NewTransactionEvent
import com.vfdeginformatica.mysuperapp.presentation.screen.new_transaction.contract.NewTransactionUiState
import com.vfdeginformatica.mysuperapp.presentation.screen.new_transaction.contract.TransactionType

/**
 * Ordem do preenchimento: cartão → crédito/débito → valor (e parcelas) → recorrência → título,
 * data, categorias e descrição. Os botões de salvar ficam fixos no rodapé.
 */
@Composable
fun NewTransactionScreen(
    uiState: NewTransactionUiState,
    onEvent: (NewTransactionEvent) -> Unit,
    modifier: Modifier = Modifier,
    onNewCard: () -> Unit = {},
) {
    if (uiState.showDatePicker) {
        FinancialDatePickerDialog(
            initialDate = uiState.date,
            onDateSelected = { onEvent(NewTransactionEvent.DateChanged(it)) },
            onDismiss = { onEvent(NewTransactionEvent.DatePickerToggled(false)) },
        )
    }

    if (uiState.isLoadingCards || uiState.isLoadingCategories) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    val isExpense = uiState.transactionType == TransactionType.EXPENSE

    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            QuickEntrySection(uiState, onEvent)

            CardSection(uiState, onEvent, onNewCard)

            if (isExpense && uiState.cardId.isNotBlank()) {
                PaymentMethodSection(uiState, onEvent)
            }

            AmountSection(uiState, onEvent)

            if (!isExpense || uiState.paymentMethod.isNotBlank()) {
                RecurringRow(uiState, onEvent)
            }

            uiState.invoiceHint?.let { InvoiceHint(it) }

            OutlinedTextField(
                value = uiState.title,
                onValueChange = { onEvent(NewTransactionEvent.TitleChanged(it)) },
                label = { Text("Título") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )

            DateField(
                date = uiState.date,
                label = "Data",
                enabled = !uiState.isLoading,
                onClick = { onEvent(NewTransactionEvent.DatePickerToggled(true)) },
            )

            CategorySection(uiState, onEvent)

            OutlinedTextField(
                value = uiState.description,
                onValueChange = { onEvent(NewTransactionEvent.DescriptionChanged(it)) },
                label = { Text("Descrição (opcional)") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2
            )

            if (uiState.canSaveAsCommon) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onEvent(NewTransactionEvent.SaveAsCommonChanged(!uiState.saveAsCommon)) },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = uiState.saveAsCommon,
                        onCheckedChange = { onEvent(NewTransactionEvent.SaveAsCommonChanged(it)) }
                    )
                    Column {
                        Text(
                            text = "Salvar como ${commonLabel(uiState.transactionType)} comum",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Text(
                            text = "Vira um atalho no topo desta tela com título, categorias, cartão e método.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        Surface(tonalElevation = 3.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val canSave = uiState.isSubmitEnabled && !uiState.isLoading
                OutlinedButton(
                    onClick = { onEvent(NewTransactionEvent.SaveAndNewClicked) },
                    enabled = canSave,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Salvar e lançar outro")
                }
                Button(
                    onClick = { onEvent(NewTransactionEvent.SaveClicked) },
                    enabled = canSave,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (uiState.isLoading) "Salvando..." else "Salvar")
                }
            }
        }
    }
}

private fun commonLabel(type: TransactionType): String =
    if (type == TransactionType.INCOME) "receita" else "gasto"

/**
 * Gastos comuns: atalhos que preenchem título, categorias, cartão e método. Os fixados pelo
 * usuário vêm primeiro (com o alfinete e o X para remover); os demais são sugeridos pelo histórico.
 */
@Composable
private fun QuickEntrySection(
    uiState: NewTransactionUiState,
    onEvent: (NewTransactionEvent) -> Unit,
) {
    if (uiState.quickEntries.isEmpty()) return
    var removing by remember { mutableStateOf<TransactionTemplate?>(null) }

    removing?.let { template ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Remover atalho") },
            text = { Text("“${template.title}” deixa de aparecer como ${commonLabel(template.type)} comum. Os lançamentos já feitos não mudam.") },
            confirmButton = {
                TextButton(onClick = {
                    onEvent(NewTransactionEvent.TemplateRemoved(template.id))
                    removing = null
                }) { Text("Remover") }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancelar") } }
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionLabel(if (uiState.transactionType == TransactionType.INCOME) "Receitas comuns" else "Gastos comuns")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            uiState.quickEntries.forEach { template ->
                if (template.isPinned) {
                    InputChip(
                        selected = false,
                        onClick = { onEvent(NewTransactionEvent.QuickEntrySelected(template)) },
                        label = { Text(template.title) },
                        leadingIcon = {
                            Icon(
                                Icons.Default.PushPin,
                                contentDescription = "Fixado",
                                modifier = Modifier.size(InputChipDefaults.IconSize)
                            )
                        },
                        trailingIcon = {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "Remover ${template.title}",
                                modifier = Modifier
                                    .size(InputChipDefaults.IconSize)
                                    .clickable { removing = template }
                            )
                        }
                    )
                } else {
                    AssistChip(
                        onClick = { onEvent(NewTransactionEvent.QuickEntrySelected(template)) },
                        label = { Text(template.title) }
                    )
                }
            }
        }
        Text(
            text = "Toque para preencher título, categorias, cartão e método. Depois é só informar o valor.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

private fun CardDto.chipLabel(): String =
    if (finalCode.isBlank()) bank else "$bank •••• $finalCode"

@Composable
private fun CardSection(
    uiState: NewTransactionUiState,
    onEvent: (NewTransactionEvent) -> Unit,
    onNewCard: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionLabel(if (uiState.transactionType == TransactionType.INCOME) "Cartão de destino" else "Cartão")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            uiState.selectableCards.forEach { card ->
                FilterChip(
                    selected = card.id == uiState.cardId,
                    onClick = { onEvent(NewTransactionEvent.CardIdChanged(card.id)) },
                    label = { Text(card.chipLabel()) }
                )
            }
            AssistChip(
                onClick = onNewCard,
                label = { Text("Novo cartão") },
                leadingIcon = {
                    Icon(
                        Icons.Default.Add,
                        contentDescription = null,
                        modifier = Modifier.size(AssistChipDefaults.IconSize)
                    )
                }
            )
        }
    }
}

private fun paymentMethodLabel(method: String): String = when (method) {
    "CREDIT" -> "Crédito"
    "DEBIT" -> "Débito"
    else -> method
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PaymentMethodSection(
    uiState: NewTransactionUiState,
    onEvent: (NewTransactionEvent) -> Unit,
) {
    val methods = uiState.selectedCard?.paymentMethods.orEmpty()
    when {
        methods.size > 1 -> SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            methods.forEachIndexed { index, method ->
                SegmentedButton(
                    selected = uiState.paymentMethod == method,
                    onClick = { onEvent(NewTransactionEvent.PaymentMethodChanged(method)) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = methods.size)
                ) {
                    Text(paymentMethodLabel(method))
                }
            }
        }

        methods.size == 1 -> Text(
            text = "Este cartão só aceita ${paymentMethodLabel(methods.first()).lowercase()}.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        else -> Text(
            text = "Este cartão não tem crédito nem débito cadastrado. Ajuste em Cartões.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AmountSection(
    uiState: NewTransactionUiState,
    onEvent: (NewTransactionEvent) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = uiState.amount,
            onValueChange = { onEvent(NewTransactionEvent.AmountChanged(it)) },
            label = {
                Text(
                    when {
                        !uiState.isInstallmentPurchase -> "Valor"
                        uiState.amountMode == AmountMode.INSTALLMENT -> "Valor de cada parcela"
                        else -> "Valor total da compra"
                    }
                )
            },
            modifier = Modifier.fillMaxWidth(),
            textStyle = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            visualTransformation = remember { CurrencyVisualTransformation() },
            singleLine = true
        )

        if (uiState.isCredit && !uiState.isRecurring) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SectionLabel("Parcelas")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    NewTransactionUiState.INSTALLMENT_QUICK_OPTIONS.forEach { option ->
                        FilterChip(
                            selected = !uiState.isCustomInstallments && uiState.installments == option.toString(),
                            onClick = { onEvent(NewTransactionEvent.InstallmentOptionSelected(option)) },
                            label = { Text(if (option == 1) "À vista" else "${option}x") }
                        )
                    }
                    FilterChip(
                        selected = uiState.isCustomInstallments,
                        onClick = { onEvent(NewTransactionEvent.CustomInstallmentsSelected) },
                        label = { Text("Outro") }
                    )
                }
            }

            if (uiState.isCustomInstallments) {
                val focusRequester = remember { FocusRequester() }
                LaunchedEffect(Unit) { focusRequester.requestFocus() }
                OutlinedTextField(
                    value = uiState.installments,
                    onValueChange = { onEvent(NewTransactionEvent.InstallmentsChanged(it)) },
                    label = { Text("Quantidade de parcelas") },
                    singleLine = true,
                    isError = uiState.installmentsError != null,
                    supportingText = {
                        Text(
                            uiState.installmentsError
                                ?: "De ${NewTransactionUiState.MIN_INSTALLMENTS} a ${NewTransactionUiState.MAX_INSTALLMENTS} parcelas"
                        )
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                )
            }
        }

        if (uiState.isInstallmentPurchase) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SectionLabel("O valor informado é")
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = uiState.amountMode == AmountMode.TOTAL,
                        onClick = { onEvent(NewTransactionEvent.AmountModeChanged(AmountMode.TOTAL)) },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
                    ) {
                        Text("Valor total")
                    }
                    SegmentedButton(
                        selected = uiState.amountMode == AmountMode.INSTALLMENT,
                        onClick = { onEvent(NewTransactionEvent.AmountModeChanged(AmountMode.INSTALLMENT)) },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
                    ) {
                        Text("Valor da parcela")
                    }
                }
                uiState.installmentSummary?.let { summary ->
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun RecurringRow(
    uiState: NewTransactionUiState,
    onEvent: (NewTransactionEvent) -> Unit,
) {
    val isIncome = uiState.transactionType == TransactionType.INCOME
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (isIncome) "Receita recorrente" else "Compra recorrente",
                style = MaterialTheme.typography.labelLarge
            )
            Text(
                text = if (isIncome) {
                    "Ex.: salário. Entra na projeção dos próximos meses."
                } else {
                    "Repete todo mês. Entra na projeção dos próximos meses."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = uiState.isRecurring,
            onCheckedChange = { onEvent(NewTransactionEvent.RecurringChanged(it)) }
        )
    }
}

@Composable
private fun InvoiceHint(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Outlined.Info, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(text = text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategorySection(
    uiState: NewTransactionUiState,
    onEvent: (NewTransactionEvent) -> Unit,
) {
    if (uiState.categoriesForType.isEmpty()) return

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        SectionLabel("Categorias")

        // Sugestão pelo título: só entra com o toque
        if (uiState.pendingSuggestions.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                uiState.pendingSuggestions.forEach { category ->
                    AssistChip(
                        onClick = { onEvent(NewTransactionEvent.CategoryToggled(category.id)) },
                        label = { Text("Sugestão: ${category.title}") },
                        leadingIcon = {
                            Icon(
                                Icons.Default.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(AssistChipDefaults.IconSize)
                            )
                        }
                    )
                }
            }
        }

        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            uiState.categoriesForType.forEach { category ->
                FilterChip(
                    selected = uiState.selectedCategories.any { it.id == category.id },
                    onClick = { onEvent(NewTransactionEvent.CategoryToggled(category.id)) },
                    label = { Text(category.title) }
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun NewTransactionScreenPreview() {
    NewTransactionScreen(
        uiState = NewTransactionUiState(
            transactionType = TransactionType.EXPENSE,
            availableCards = listOf(
                CardDto(id = "c1", bank = "Nubank", finalCode = "1234", paymentMethods = listOf("DEBIT", "CREDIT"), closingDay = 5)
            ),
            cardId = "c1",
            paymentMethod = "CREDIT",
            amount = "1000",
            installments = "10",
            amountMode = AmountMode.INSTALLMENT,
        ),
        onEvent = {}
    )
}
