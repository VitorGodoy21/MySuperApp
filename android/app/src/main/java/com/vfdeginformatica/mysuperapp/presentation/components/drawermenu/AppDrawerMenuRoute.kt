package com.vfdeginformatica.mysuperapp.presentation.components.drawermenu

import android.widget.Toast
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.vfdeginformatica.mysuperapp.Screen
import com.vfdeginformatica.mysuperapp.nfc.navigation.SharedNfcRoutes
import com.vfdeginformatica.mysuperapp.presentation.common.getFragmentActivity
import com.vfdeginformatica.mysuperapp.presentation.components.drawermenu.contract.AppDrawerMenuEffect
import com.vfdeginformatica.mysuperapp.presentation.components.drawermenu.contract.AppDrawerMenuEvent

@Composable
fun AppDrawerMenuRoute(
    viewModel: AppDrawerMenuViewModel = hiltViewModel(),
    navController: NavHostController,
    content: @Composable (
        onToggleDrawer: () -> Unit
    ) -> Unit
) {

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackBarHost = remember { SnackbarHostState() }
    val context = LocalContext.current
    val activity = remember { context.getFragmentActivity() }

    LaunchedEffect(Unit) {
        viewModel.effect.collect { effect ->
            when (effect) {
                is AppDrawerMenuEffect.Navigate -> {
                    navController.navigate(effect.route) {
                        popUpTo(effect.route) {
                            inclusive = true
                        }
                        launchSingleTop = true
                    }
                }

                AppDrawerMenuEffect.NavigateToLogin -> {
                    navController.navigate(Screen.LoginScreen.route) {
                        popUpTo(Screen.LoginScreen.route) {
                            inclusive = true
                        }
                        launchSingleTop = true
                    }
                }

                is AppDrawerMenuEffect.ShowToastMessage -> {
                    Toast.makeText(context, effect.msg, Toast.LENGTH_SHORT).show()
                }

                is AppDrawerMenuEffect.ShowSnackBarMessage -> {
                    snackBarHost.showSnackbar(effect.msg)
                }

                AppDrawerMenuEffect.NavigateToHome -> {
                    navController.navigate(Screen.HomeScreen.route) {
                        popUpTo(Screen.HomeScreen.route) {
                            inclusive = true
                        }
                        launchSingleTop = true
                    }
                }
            }
        }
    }

    AppDrawerMenuScreen(
        state = state,
        onEvent = viewModel::onEvent,
        onLogout = { viewModel.logout() },
        onHome = { viewModel.goHome() },
        onFinancialManagement = { viewModel.navigateWithBiometric(Screen.FinancialScreen.route, activity = activity) },
        onFinancialCards = { viewModel.navigateWithBiometric(Screen.CardListScreen.route, activity = activity) },
        onFinancialCategories = { viewModel.navigateWithBiometric(Screen.CategoryListScreen.route, activity = activity) },
        onWorkoutBodyMeasurements = {
            viewModel.navigateWithBiometric(Screen.BodyMeasurementListScreen.route, passwordRequired = false, activity = activity)
        },
        onWorkoutExercises = {
            viewModel.navigateWithBiometric(Screen.ExerciseListScreen.route, passwordRequired = false, activity = activity)
        },
        onWorkoutWorkouts = {
            viewModel.navigateWithBiometric(Screen.WorkoutListScreen.route, passwordRequired = false, activity = activity)
        },
        onWorkoutDiet = {
            viewModel.navigateWithBiometric(Screen.DietDetailScreen.route, passwordRequired = false, activity = activity)
        },
        onQrCode = { viewModel.navigateWithBiometric(Screen.QrCodeListScreen.route, activity = activity) },
        onNfc = { viewModel.navigateWithBiometric(SharedNfcRoutes.NFC_SCREEN, activity = activity) },
        onSettings = {
            viewModel.navigateWithBiometric(Screen.SettingsScreen.route, passwordRequired = false, activity = activity)
        },
        onRecipes = {
            viewModel.navigateWithBiometric(Screen.RecipeListScreen.route, passwordRequired = false, activity = activity)
        },
        onVault = {
            viewModel.navigateWithBiometric(Screen.VaultListScreen.route, passwordRequired = false, activity = activity)
        },
        onResume = { viewModel.onEvent(AppDrawerMenuEvent.OnResume) }
    ) {
        content {
            if (state.isOpen) {
                viewModel.onEvent(AppDrawerMenuEvent.Close)
            } else {
                viewModel.onEvent(AppDrawerMenuEvent.Open)
            }
        }
    }

}