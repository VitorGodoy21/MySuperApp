package com.vfdeginformatica.mysuperapp.presentation.screen.security_lock

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.vfdeginformatica.mysuperapp.presentation.screen.security_lock.contract.SecurityLockEvent
import com.vfdeginformatica.mysuperapp.presentation.screen.security_lock.contract.SecurityLockUiState

@Composable
fun SecurityLockScreen(
    state: SecurityLockUiState,
    onEvent: (SecurityLockEvent) -> Unit,
    modifier: Modifier = Modifier,
    /** `true` = não há bloqueio conhecido, mas o servidor não confirma há tempo demais. */
    needsConnection: Boolean = false,
) {
    if (needsConnection) {
        ConnectionRequired(state, onEvent, modifier)
        return
    }
    var showPassword by remember { mutableStateOf(false) }
    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                Icons.Default.Lock,
                contentDescription = null,
                modifier = Modifier.size(56.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(16.dp))
            Text("App bloqueado", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(
                "O bloqueio foi pedido pelo portal web. Digite a senha de segurança para continuar.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(24.dp))
            OutlinedTextField(
                value = state.password,
                onValueChange = { onEvent(SecurityLockEvent.PasswordChanged(it)) },
                label = { Text("Senha de segurança") },
                singleLine = true,
                enabled = !state.isChecking && !state.isSigningOut && !state.portalOnly,
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onEvent(SecurityLockEvent.Submit) }),
                trailingIcon = {
                    IconButton(onClick = { showPassword = !showPassword }) {
                        Icon(
                            if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = if (showPassword) "Ocultar senha" else "Mostrar senha",
                        )
                    }
                },
                isError = state.message != null,
                modifier = Modifier.fillMaxWidth(),
            )
            val message = listOfNotNull(
                state.message,
                "Tente de novo em ${state.waitLabel}.".takeIf { state.waitSeconds > 0 },
            ).joinToString(" ")
            if (message.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                )
            }
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = { onEvent(SecurityLockEvent.Submit) },
                enabled = state.canSubmit,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (state.isChecking) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text("Desbloquear")
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "Esqueceu a senha? Troque-a ou libere o bloqueio pelo portal, com a senha da sua conta.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(16.dp))
            TextButton(
                onClick = { onEvent(SecurityLockEvent.SignOut) },
                enabled = !state.isSigningOut && !state.isChecking,
            ) {
                Text("Sair da conta")
            }
        }
    }
}

@Composable
private fun ConnectionRequired(state: SecurityLockUiState, onEvent: (SecurityLockEvent) -> Unit, modifier: Modifier) {
    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(32.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                Icons.Default.Lock,
                contentDescription = null,
                modifier = Modifier.size(56.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.height(16.dp))
            Text("Conecte-se para continuar", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(
                "Faz tempo que o aplicativo não consegue confirmar com o servidor se há um bloqueio pedido pelo portal. " +
                    "Conecte o aparelho à internet para abrir.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            state.message?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
            }
            Spacer(Modifier.height(24.dp))
            Button(
                onClick = { onEvent(SecurityLockEvent.Retry) },
                enabled = !state.isChecking && !state.isSigningOut,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (state.isChecking) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text("Tentar novamente")
                }
            }
            Spacer(Modifier.height(16.dp))
            TextButton(
                onClick = { onEvent(SecurityLockEvent.SignOut) },
                enabled = !state.isSigningOut && !state.isChecking,
            ) {
                Text("Sair da conta")
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun SecurityLockScreenPreview() {
    SecurityLockScreen(
        state = SecurityLockUiState(message = "Muitas tentativas erradas.", waitSeconds = 95),
        onEvent = {},
    )
}
