package com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_list

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.vfdeginformatica.mysuperapp.domain.model.VaultPassword
import com.vfdeginformatica.mysuperapp.domain.model.VaultPasswordSection
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_list.contract.VaultPasswordListEvent
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_list.contract.VaultPasswordListUiState
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VaultPasswordListScreen(
    state: VaultPasswordListUiState,
    onEvent: (VaultPasswordListEvent) -> Unit,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val sections = state.sections
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    // Posição do cabeçalho de cada seção na lista, para a régua de letras saltar até ele.
    val headerIndex = buildMap {
        var index = 0
        sections.forEach { section ->
            put(section.label, index)
            index += section.items.size + 1
        }
    }
    val letters = sections.filterNot { it.isFavorites }.map { it.label }

    Column(modifier.fillMaxSize()) {
        OutlinedTextField(
            value = state.query,
            onValueChange = { onEvent(VaultPasswordListEvent.QueryChanged(it)) },
            label = { Text("Buscar por título, usuário ou site") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 8.dp),
        )
        Box(Modifier.fillMaxSize()) {
            when {
                state.isLoading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                state.error != null -> Column(
                    Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(state.error, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = { onEvent(VaultPasswordListEvent.Refresh) }) { Text("Tentar novamente") }
                }
                sections.isEmpty() -> Text(
                    text = if (state.passwords.isEmpty()) "Nenhuma senha guardada. Toque em Adicionar para cadastrar a primeira."
                    else "Nenhuma senha encontrada.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(32.dp),
                )
                else -> Row(Modifier.fillMaxSize()) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        // Espaço no fim para o botão de adicionar não cobrir o último item.
                        contentPadding = PaddingValues(bottom = 88.dp),
                    ) {
                        sections.forEach { section ->
                            stickyHeader(key = "header:${section.label}") { SectionHeader(section) }
                            items(
                                items = section.items,
                                key = { (if (section.isFavorites) "favorite:" else "item:") + it.id },
                            ) { password -> PasswordRow(password) { onOpen(password.id) } }
                        }
                    }
                    if (letters.size > 1) {
                        LetterRail(letters) { letter ->
                            headerIndex[letter]?.let { index -> scope.launch { listState.scrollToItem(index) } }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(section: VaultPasswordSection) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (section.isFavorites) {
            Icon(Icons.Default.Star, contentDescription = null, modifier = Modifier.size(16.dp))
        }
        Text(
            text = section.label,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PasswordRow(password: VaultPassword, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(password.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val detail = listOf(password.username, password.url).filter { it.isNotBlank() }.joinToString(" • ")
            if (detail.isNotEmpty()) {
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (password.isFavorite) {
            Icon(Icons.Default.Star, contentDescription = "Favorita", tint = MaterialTheme.colorScheme.primary)
        }
    }
}

/** Régua lateral: tocar ou arrastar sobre uma letra leva a lista até o grupo dela. */
@Composable
private fun LetterRail(letters: List<String>, onLetter: (String) -> Unit) {
    val current = rememberUpdatedState(letters)
    val select = rememberUpdatedState(onLetter)
    fun pick(y: Float, height: Int) {
        val all = current.value
        if (all.isEmpty() || height <= 0) return
        select.value(all[(y / height * all.size).toInt().coerceIn(0, all.lastIndex)])
    }
    Column(
        modifier = Modifier
            .width(28.dp)
            .fillMaxHeight()
            .padding(vertical = 8.dp)
            .semantics { contentDescription = "Ir para a letra" }
            .pointerInput(Unit) { detectTapGestures { pick(it.y, size.height) } }
            .pointerInput(Unit) { detectVerticalDragGestures { change, _ -> pick(change.position.y, size.height) } },
        verticalArrangement = Arrangement.SpaceEvenly,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        letters.forEach { letter ->
            Text(letter, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun VaultPasswordListScreenPreview() {
    VaultPasswordListScreen(
        state = VaultPasswordListUiState(
            isLoading = false,
            passwords = listOf(
                VaultPassword("1", "Amazon", "vitor@example.com", "x", "amazon.com.br", isFavorite = true),
                VaultPassword("2", "Banco", "1234-5", "x"),
                VaultPassword("3", "Netflix", "vitor@example.com", "x"),
            ),
        ),
        onEvent = {},
        onOpen = {},
    )
}
