package com.vfdeginformatica.mysuperapp.presentation.screen.new_transaction

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import com.vfdeginformatica.mysuperapp.presentation.common.CurrencyVisualTransformation
import com.vfdeginformatica.mysuperapp.presentation.common.DateField
import com.vfdeginformatica.mysuperapp.presentation.common.FinancialDatePickerDialog
import com.vfdeginformatica.mysuperapp.presentation.screen.new_transaction.contract.NewTransactionEvent
import com.vfdeginformatica.mysuperapp.presentation.screen.new_transaction.contract.NewTransactionUiState
import com.vfdeginformatica.mysuperapp.presentation.screen.new_transaction.contract.TransactionType

private const val RECURRING_OPTION = "Compra Recorrente"
private const val CUSTOM_OPTION = "Outro…"

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NewTransactionScreen(
    uiState: NewTransactionUiState,
    onEvent: (NewTransactionEvent) -> Unit,
    modifier: Modifier = Modifier,
    onNewCard: () -> Unit = {},
) {
    var cardMenuExpanded by remember { mutableStateOf(false) }
    var paymentMethodMenuExpanded by remember { mutableStateOf(false) }
    var installmentsMenuExpanded by remember { mutableStateOf(false) }

    val selectedCard = remember(uiState.cardId, uiState.availableCards) {
        uiState.availableCards?.find { it.id == uiState.cardId }
    }
    val selectedCardLabel = selectedCard?.bank ?: ""
    val availablePaymentMethods = selectedCard?.paymentMethods ?: emptyList()

    if (uiState.showDatePicker) {
        FinancialDatePickerDialog(
            initialDate = uiState.date,
            onDateSelected = { onEvent(NewTransactionEvent.DateChanged(it)) },
            onDismiss = { onEvent(NewTransactionEvent.DatePickerToggled(false)) },
        )
    }

    if (uiState.isLoadingCards || uiState.isLoadingCategories) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
    } else {
        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Campos Iniciais
            OutlinedTextField(
                value = uiState.title,
                onValueChange = { onEvent(NewTransactionEvent.TitleChanged(it)) },
                label = { Text("Título") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )

            OutlinedTextField(
                value = uiState.amount,
                onValueChange = { onEvent(NewTransactionEvent.AmountChanged(it)) },
                label = { Text("Valor") },
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                visualTransformation = remember { CurrencyVisualTransformation() },
                singleLine = true
            )

            DateField(
                date = uiState.date,
                label = "Data",
                enabled = !uiState.isLoading,
                onClick = { onEvent(NewTransactionEvent.DatePickerToggled(true)) },
            )

            OutlinedTextField(
                value = uiState.description,
                onValueChange = { onEvent(NewTransactionEvent.DescriptionChanged(it)) },
                label = { Text("Descrição (Opcional)") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2
            )

            // 2. Seção de Cartão e Pagamento
            Text(
                text = "Cartão e Pagamento",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )

            ExposedDropdownMenuBox(
                expanded = cardMenuExpanded,
                onExpandedChange = { cardMenuExpanded = it },
            ) {
                OutlinedTextField(
                    value = selectedCardLabel,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Escolha o Cartão") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = cardMenuExpanded) },
                    modifier = Modifier
                        .menuAnchor()
                        .fillMaxWidth()
                )
                ExposedDropdownMenu(
                    expanded = cardMenuExpanded,
                    onDismissRequest = { cardMenuExpanded = false },
                ) {
                    uiState.selectableCards.forEach { card ->
                        DropdownMenuItem(
                            text = { Text(card.bank) },
                            onClick = {
                                onEvent(NewTransactionEvent.CardIdChanged(card.id))
                                cardMenuExpanded = false
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = "＋ Cadastrar novo cartão",
                                color = MaterialTheme.colorScheme.primary
                            )
                        },
                        onClick = {
                            cardMenuExpanded = false
                            onNewCard()
                        }
                    )
                }
            }

            // 3. Método de Pagamento (apenas para Despesas)
            if (uiState.transactionType == TransactionType.EXPENSE && uiState.cardId.isNotBlank()) {
                if (availablePaymentMethods.size > 1) {
                    ExposedDropdownMenuBox(
                        expanded = paymentMethodMenuExpanded,
                        onExpandedChange = { paymentMethodMenuExpanded = it },
                    ) {
                        OutlinedTextField(
                            value = uiState.paymentMethod,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Método de Pagamento") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = paymentMethodMenuExpanded) },
                            modifier = Modifier
                                .menuAnchor()
                                .fillMaxWidth()
                        )
                        ExposedDropdownMenu(
                            expanded = paymentMethodMenuExpanded,
                            onDismissRequest = { paymentMethodMenuExpanded = false },
                        ) {
                            availablePaymentMethods.forEach { method ->
                                DropdownMenuItem(
                                    text = { Text(method) },
                                    onClick = {
                                        onEvent(NewTransactionEvent.PaymentMethodChanged(method))
                                        paymentMethodMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                } else if (availablePaymentMethods.size == 1) {
                    OutlinedTextField(
                        value = uiState.paymentMethod,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Método de Pagamento") },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = false
                    )
                }
            }

            // Recorrência para Receitas (ex.: salário — usado na projeção do próximo mês)
            if (uiState.transactionType == TransactionType.INCOME) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Receita recorrente",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Text(
                            text = "Ex.: salário. Entra na projeção dos próximos meses.",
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

            // Campos Adicionais (Apenas para Despesas)
            if (uiState.transactionType == TransactionType.EXPENSE) {
                // Recorrência para Débito (ex.: assinatura debitada em conta)
                if (uiState.paymentMethod == "DEBIT") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Compra recorrente",
                                style = MaterialTheme.typography.labelLarge
                            )
                            Text(
                                text = "Repete todo mês. Entra na projeção dos próximos meses.",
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

                // 4. Campo de Parcelas e Recorrência (Apenas para CRÉDITO)
                if (uiState.paymentMethod == "CREDIT") {
                    val installmentOptions = listOf(RECURRING_OPTION) +
                        NewTransactionUiState.INSTALLMENT_QUICK_OPTIONS.map { it.toString() } +
                        listOf(CUSTOM_OPTION)

                    ExposedDropdownMenuBox(
                        expanded = installmentsMenuExpanded,
                        onExpandedChange = { installmentsMenuExpanded = it },
                    ) {
                        OutlinedTextField(
                            value = when {
                                uiState.isRecurring -> RECURRING_OPTION
                                uiState.isCustomInstallments -> CUSTOM_OPTION
                                else -> uiState.installments
                            },
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Número de Parcelas / Recorrência") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = installmentsMenuExpanded) },
                            modifier = Modifier
                                .menuAnchor()
                                .fillMaxWidth()
                        )
                        ExposedDropdownMenu(
                            expanded = installmentsMenuExpanded,
                            onDismissRequest = { installmentsMenuExpanded = false },
                        ) {
                            installmentOptions.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(option) },
                                    onClick = {
                                        when (option) {
                                            RECURRING_OPTION -> {
                                                onEvent(NewTransactionEvent.InstallmentOptionSelected(1))
                                                onEvent(NewTransactionEvent.RecurringChanged(true))
                                            }
                                            CUSTOM_OPTION -> onEvent(NewTransactionEvent.CustomInstallmentsSelected)
                                            else -> onEvent(NewTransactionEvent.InstallmentOptionSelected(option.toInt()))
                                        }
                                        installmentsMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    if (uiState.isCustomInstallments && !uiState.isRecurring) {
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
            }

            // Categorias (filtradas pelo tipo: despesa ou receita)
            if (uiState.categoriesForType.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Categorias",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        uiState.categoriesForType.forEach { category ->
                            val isSelected = uiState.selectedCategories.any { it.id == category.id }
                            FilterChip(
                                selected = isSelected,
                                onClick = { onEvent(NewTransactionEvent.CategoryToggled(category.id)) },
                                label = { Text(category.title) }
                            )
                        }
                    }
                }
            }

            Button(
                onClick = { onEvent(NewTransactionEvent.SaveClicked) },
                modifier = Modifier.fillMaxWidth(),
                enabled = uiState.isSubmitEnabled && !uiState.isLoading,
            ) {
                Text(if (uiState.isLoading) "Salvando..." else "Salvar Transação")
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
            isLoadingCards = false,
            selectedCategories = listOf()
        ),
        onEvent = {}
    )
}
