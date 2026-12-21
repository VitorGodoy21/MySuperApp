package com.vfdeginformatica.mysuperapp.presentation.my_super_app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.vfdeginformatica.mysuperapp.Screen

@Composable
fun SplashRoute(
    status: SessionUiState,
    onNavigate: (String) -> Unit
) {

    if (status.isLoading) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
    }

    // A sessão pode já estar carregada quando esta tela aparece (a navegação só é montada depois
    // da verificação do bloqueio remoto). Navegar durante a primeira composição do NavHost derruba
    // o app: ele ainda está exibindo este destino. Por isso a navegação espera o primeiro quadro.
    LaunchedEffect(status.isLoggedIn, status.isLoggedOut) {
        val route = when {
            status.isLoggedIn -> Screen.HomeScreen.route
            status.isLoggedOut -> Screen.LoginScreen.route
            else -> return@LaunchedEffect
        }
        withFrameNanos { }
        onNavigate(route)
    }
}