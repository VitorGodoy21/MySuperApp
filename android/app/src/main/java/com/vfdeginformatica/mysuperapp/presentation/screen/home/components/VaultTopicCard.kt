package com.vfdeginformatica.mysuperapp.presentation.screen.home.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.runtime.Composable

/** Não mostra contagens: o conteúdo do cofre só é lido depois do desbloqueio. */
@Composable
fun VaultTopicCard(onOpen: () -> Unit) {
    val colors = HomeColors.vault()
    HomeTopicCard(
        title = "Cofre",
        subtitle = "Arquivos e notas criptografados neste aparelho",
        icon = Icons.Default.Lock,
        colors = colors,
        onHeaderClick = onOpen,
    ) {
        HomeShortcutChip("Abrir cofre", Icons.Default.LockOpen, colors, onOpen)
    }
}
