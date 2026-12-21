package com.vfdeginformatica.mysuperapp.presentation.my_super_app

import android.util.Log
import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.vfdeginformatica.mysuperapp.Screen
import com.vfdeginformatica.mysuperapp.domain.model.QrCode
import com.vfdeginformatica.mysuperapp.domain.model.SecurityLockStatus
import com.vfdeginformatica.mysuperapp.presentation.common.FeatureDisabledScreen
import com.vfdeginformatica.mysuperapp.presentation.common.FeatureGate
import com.vfdeginformatica.mysuperapp.presentation.common.getFragmentActivity
import com.vfdeginformatica.mysuperapp.presentation.common.ui.theme.MySuperAppTheme
import com.vfdeginformatica.mysuperapp.presentation.screen.access_log_map.accessLogMapRoute
import com.vfdeginformatica.mysuperapp.presentation.screen.card_detail.CardDetailRoute
import com.vfdeginformatica.mysuperapp.presentation.screen.card_invoice.CardInvoiceRoute
import com.vfdeginformatica.mysuperapp.presentation.screen.card_list.CardListRoute
import com.vfdeginformatica.mysuperapp.presentation.screen.category_expenses.CategoryExpensesRoute
import com.vfdeginformatica.mysuperapp.presentation.screen.category_detail.CategoryDetailRoute
import com.vfdeginformatica.mysuperapp.presentation.screen.body_measurement_detail.BodyMeasurementDetailRoute
import com.vfdeginformatica.mysuperapp.presentation.screen.body_measurement_list.BodyMeasurementListRoute
import com.vfdeginformatica.mysuperapp.presentation.screen.exercise_detail.ExerciseDetailRoute
import com.vfdeginformatica.mysuperapp.presentation.screen.exercise_list.ExerciseListRoute
import com.vfdeginformatica.mysuperapp.presentation.screen.workout_detail.WorkoutDetailRoute
import com.vfdeginformatica.mysuperapp.presentation.screen.workout_hub.WorkoutHubRoute
import com.vfdeginformatica.mysuperapp.presentation.screen.workout_history.WorkoutHistoryRoute
import com.vfdeginformatica.mysuperapp.presentation.screen.diet_view.DietViewRoute
import com.vfdeginformatica.mysuperapp.presentation.screen.diet_detail.DietDetailRoute
import com.vfdeginformatica.mysuperapp.presentation.screen.workout_view.WorkoutViewRoute
import com.vfdeginformatica.mysuperapp.presentation.screen.workout_list.WorkoutListRoute
import com.vfdeginformatica.mysuperapp.presentation.screen.category_list.CategoryListRoute
import com.vfdeginformatica.mysuperapp.presentation.screen.financial.FinancialRoute
import com.vfdeginformatica.mysuperapp.presentation.screen.financial_report.FinancialReportRoute
import com.vfdeginformatica.mysuperapp.presentation.screen.home.HomeRoute
import com.vfdeginformatica.mysuperapp.presentation.screen.recipe_list.RecipeListRoute
import com.vfdeginformatica.mysuperapp.presentation.screen.recipe_view.RecipeViewRoute
import com.vfdeginformatica.mysuperapp.presentation.screen.recipe_detail.RecipeDetailRoute
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_backup_files.VaultBackupFilesRoute
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_file_view.VaultFileViewRoute
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_list.VaultListRoute
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_note_detail.VaultNoteDetailRoute
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_detail.VaultPasswordDetailRoute
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_list.VaultPasswordListRoute
import com.vfdeginformatica.mysuperapp.presentation.screen.vault_password_sync.VaultPasswordSyncRoute
import com.vfdeginformatica.mysuperapp.presentation.screen.login.LoginRoute
import com.vfdeginformatica.mysuperapp.presentation.screen.mural_comments.muralCommentsRoute
import com.vfdeginformatica.mysuperapp.presentation.screen.new_card.NewCardRoute
import com.vfdeginformatica.mysuperapp.presentation.screen.new_transaction.NewTransactionRoute
import com.vfdeginformatica.mysuperapp.presentation.screen.notifications.NotificationsRoute
import com.vfdeginformatica.mysuperapp.presentation.screen.spotify_connection.SpotifyConnectionRoute
import com.vfdeginformatica.mysuperapp.presentation.screen.qrcode.QrCodeRoute
import com.vfdeginformatica.mysuperapp.presentation.screen.qrcode.QrCodeViewModel
import com.vfdeginformatica.mysuperapp.presentation.screen.qrcode_list.QrCodeListRoute
import com.vfdeginformatica.mysuperapp.presentation.screen.security_lock.SecurityLockRoute
import com.vfdeginformatica.mysuperapp.presentation.screen.settings.SettingsRoute
import com.vfdeginformatica.mysuperapp.nfc.navigation.SharedNfcRoutes
import com.vfdeginformatica.mysuperapp.nfc.presentation.screen.nfc.NfcRoute

@Composable
fun MySuperApp(
    sessionViewModel: SessionViewModel = hiltViewModel(),
    deepLinkViewModel: NotificationDeepLinkViewModel = hiltViewModel()
) {
    val state by sessionViewModel.uiState.collectAsStateWithLifecycle()
    val featureFlags by sessionViewModel.featureFlags.collectAsStateWithLifecycle()
    val securityLock by sessionViewModel.securityLock.collectAsStateWithLifecycle()
    // Trocado a cada bloqueio: a navegação recomeça do zero depois dele, sem a pilha de telas nem
    // os dados em memória de antes (inclusive ao sair da conta pela tela de bloqueio).
    // Guardado no estado salvo: depois de girar a tela o número não volta a um valor já usado, que
    // traria de volta a pilha de telas guardada sob ele.
    var navigationEpoch by rememberSaveable { mutableIntStateOf(0) }
    val pendingQrCodeId by deepLinkViewModel.pendingQrCodeId.collectAsStateWithLifecycle()
    val pendingReportMonth by deepLinkViewModel.pendingReportMonth.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = (context.getFragmentActivity())

    MySuperAppTheme {
        Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
            Log.d("MainActivity", "onCreate: $innerPadding")
            val navController = key(navigationEpoch) { rememberNavController() }
            val currentRoute = navController.currentBackStackEntryAsState().value?.destination?.route
            // Último bloqueio: destinos de tópicos desativados no painel web mostram aviso no lugar da tela.
            val blockedFeature = FeatureGate.blockedBy(featureFlags, currentRoute)

            // Bloqueio remoto: enquanto não está liberado, nenhuma tela do app é montada. Fica antes
            // dos efeitos de notificação, que navegam e só podem rodar com a navegação montada.
            if (securityLock != SecurityLockStatus.UNLOCKED) {
                if (securityLock == SecurityLockStatus.CHECKING) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                } else {
                    LaunchedEffect(Unit) { navigationEpoch++ }
                    SecurityLockRoute(
                        needsConnection = securityLock == SecurityLockStatus.UNVERIFIED,
                        modifier = Modifier.padding(innerPadding),
                    )
                }
                return@Scaffold
            }

            // Toque em notificação de QR Code: resolve após a sessão estar logada.
            LaunchedEffect(pendingQrCodeId, state.isLoggedIn) {
                if (pendingQrCodeId != null && state.isLoggedIn) {
                    deepLinkViewModel.consumePending(activity)
                }
            }
            LaunchedEffect(pendingReportMonth, state.isLoggedIn) {
                if (pendingReportMonth != null && state.isLoggedIn) {
                    deepLinkViewModel.consumePendingReport(activity)
                }
            }

            LaunchedEffect(Unit) {
                deepLinkViewModel.effect.collect { effect ->
                    when (effect) {
                        is NotificationDeepLinkEffect.OpenQrCode ->
                            navController.navigate(Screen.QrCodeScreen.createRoute(effect.qrCode)) {
                                launchSingleTop = true
                            }

                        is NotificationDeepLinkEffect.Navigate ->
                            navController.navigate(effect.route) { launchSingleTop = true }

                        is NotificationDeepLinkEffect.ShowToast ->
                            Toast.makeText(context, effect.message, Toast.LENGTH_SHORT).show()
                    }
                }
            }

            Box(modifier = Modifier.fillMaxSize()) {
            NavHost(
                navController = navController,
                startDestination = Screen.SplashScreen.route
            ) {
                composable(route = Screen.SplashScreen.route) {
                    SplashRoute(
                        status = state,
                        onNavigate = { route ->
                            navController.navigate(route) {
                                popUpTo(Screen.SplashScreen.route) { inclusive = true }
                                launchSingleTop = true
                            }
                        }
                    )
                }

                composable(route = Screen.LoginScreen.route) {
                    LoginRoute(
                        onNavigateHome = {
                            navController.navigate(Screen.HomeScreen.route) {
                                popUpTo(Screen.SplashScreen.route) {
                                    inclusive = true
                                }
                                launchSingleTop = true
                            }
                        }
                    )
                }

                composable(route = Screen.HomeScreen.route) {
                    HomeRoute(
                        navController = navController,
                        activity = activity,
                        onNavigate = { route ->
                            navController.navigate(route)
                        }
                    )
                }

                composable(route = Screen.RecipeListScreen.route) {
                    RecipeListRoute(
                        onNavigateUp = { navController.navigateUp() },
                        onAdd = { navController.navigate(Screen.RecipeDetailScreen.createRoute()) },
                        onOpen = { navController.navigate(Screen.RecipeViewScreen.createRoute(it)) },
                    )
                }
                composable(
                    route = Screen.RecipeViewScreen.route,
                    arguments = listOf(navArgument(Screen.RecipeViewScreen.RECIPE_ID) { type = NavType.StringType }),
                ) {
                    RecipeViewRoute(
                        onNavigateUp = { navController.navigateUp() },
                        onEdit = { navController.navigate(Screen.RecipeDetailScreen.createRoute(it)) },
                    )
                }
                composable(
                    route = Screen.RecipeDetailScreen.route,
                    arguments = listOf(navArgument(Screen.RecipeDetailScreen.RECIPE_ID) {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    }),
                ) { entry ->
                    RecipeDetailRoute(
                        onNavigateUp = { navController.navigateUp() },
                        onSaved = { id ->
                            if (entry.arguments?.getString(Screen.RecipeDetailScreen.RECIPE_ID).isNullOrBlank()) {
                                navController.navigate(Screen.RecipeViewScreen.createRoute(id)) {
                                    popUpTo(Screen.RecipeDetailScreen.route) { inclusive = true }
                                }
                            } else navController.navigateUp()
                        },
                    )
                }

                composable(route = Screen.VaultListScreen.route) {
                    VaultListRoute(
                        onNavigateUp = { navController.navigateUp() },
                        onOpenFile = { navController.navigate(Screen.VaultFileViewScreen.createRoute(it)) },
                        onOpenNote = { id, folderId ->
                            navController.navigate(Screen.VaultNoteDetailScreen.createRoute(id, folderId))
                        },
                        onOpenPasswords = { navController.navigate(Screen.VaultPasswordListScreen.route) },
                        onOpenBackup = { navController.navigate(Screen.VaultPasswordSyncScreen.route) },
                    )
                }
                composable(route = Screen.VaultPasswordListScreen.route) {
                    VaultPasswordListRoute(
                        onNavigateUp = { navController.navigateUp() },
                        onOpen = { navController.navigate(Screen.VaultPasswordDetailScreen.createRoute(it)) },
                        onOpenSync = { navController.navigate(Screen.VaultPasswordSyncScreen.route) },
                    )
                }
                composable(
                    route = Screen.VaultPasswordDetailScreen.route,
                    arguments = listOf(navArgument(Screen.VaultPasswordDetailScreen.ENTRY_ID) {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    }),
                ) {
                    VaultPasswordDetailRoute(onNavigateUp = { navController.navigateUp() })
                }
                composable(route = Screen.VaultPasswordSyncScreen.route) {
                    VaultPasswordSyncRoute(
                        onNavigateUp = { navController.navigateUp() },
                        onOpenFiles = { navController.navigate(Screen.VaultBackupFilesScreen.route) },
                    )
                }
                composable(route = Screen.VaultBackupFilesScreen.route) {
                    VaultBackupFilesRoute(onNavigateUp = { navController.navigateUp() })
                }
                composable(
                    route = Screen.VaultFileViewScreen.route,
                    arguments = listOf(navArgument(Screen.VaultFileViewScreen.ENTRY_ID) { type = NavType.StringType }),
                ) {
                    VaultFileViewRoute(onNavigateUp = { navController.navigateUp() })
                }
                composable(
                    route = Screen.VaultNoteDetailScreen.route,
                    arguments = listOf(
                        navArgument(Screen.VaultNoteDetailScreen.ENTRY_ID) {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        },
                        navArgument(Screen.VaultNoteDetailScreen.FOLDER_ID) {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        },
                    ),
                ) {
                    VaultNoteDetailRoute(onNavigateUp = { navController.navigateUp() })
                }

                composable(route = Screen.FinancialScreen.route) {
                    FinancialRoute(
                        onNavigateUp = {
                            navController.navigateUp()
                        },
                        onNewTransaction = { type ->
                            navController.navigate(Screen.NewTransactionScreen.createRoute(type.name))
                        },
                        onCardInvoice = { cardId, invoiceMonth ->
                            navController.navigate(
                                Screen.CardInvoiceScreen.createRoute(cardId, invoiceMonth)
                            )
                        },
                        onCategoryExpenses = { month ->
                            navController.navigate(
                                Screen.CategoryExpensesScreen.createRoute(month)
                            )
                        },
                        onReport = { month ->
                            navController.navigate(Screen.FinancialReportScreen.createRoute(month))
                        }
                    )
                }

                composable(
                    route = Screen.FinancialReportScreen.route,
                    arguments = listOf(
                        navArgument(Screen.FinancialReportScreen.MONTH) {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        }
                    )
                ) {
                    FinancialReportRoute(
                        onNavigateUp = { navController.navigateUp() }
                    )
                }

                composable(
                    route = Screen.CategoryExpensesScreen.route,
                    arguments = listOf(
                        navArgument(Screen.CategoryExpensesScreen.MONTH) {
                            type = NavType.StringType
                        }
                    )
                ) {
                    CategoryExpensesRoute(
                        onNavigateUp = { navController.navigateUp() }
                    )
                }

                composable(
                    route = Screen.CardInvoiceScreen.route,
                    arguments = listOf(
                        navArgument(Screen.CardInvoiceScreen.CARD_ID) {
                            type = NavType.StringType
                        },
                        navArgument(Screen.CardInvoiceScreen.INVOICE_MONTH) {
                            type = NavType.StringType
                        }
                    )
                ) {
                    CardInvoiceRoute(
                        onNavigateUp = {
                            navController.navigateUp()
                        }
                    )
                }

                composable(
                    route = Screen.NewTransactionScreen.route,
                    arguments = listOf(
                        navArgument(Screen.NewTransactionScreen.TRANSACTION_TYPE) {
                            type = NavType.StringType
                        }
                    )
                ) {
                    NewTransactionRoute(
                        onNavigateUp = {
                            navController.navigateUp()
                        },
                        onNewCard = {
                            navController.navigate(Screen.NewCardScreen.route)
                        }
                    )
                }

                composable(route = Screen.NewCardScreen.route) {
                    NewCardRoute(
                        onNavigateUp = {
                            navController.navigateUp()
                        }
                    )
                }

                composable(route = Screen.CardListScreen.route) {
                    CardListRoute(
                        onNavigateUp = {
                            navController.navigateUp()
                        },
                        onNavigateToCardDetail = { cardId ->
                            navController.navigate(Screen.CardDetailScreen.createRoute(cardId))
                        },
                        onNavigateToNewCard = {
                            navController.navigate(Screen.NewCardScreen.route)
                        }
                    )
                }

                composable(
                    route = Screen.CardDetailScreen.route,
                    arguments = listOf(
                        navArgument(Screen.CardDetailScreen.CARD_ID) {
                            type = NavType.StringType
                        }
                    )
                ) {
                    CardDetailRoute(
                        onNavigateUp = {
                            navController.navigateUp()
                        }
                    )
                }

                composable(route = Screen.CategoryListScreen.route) {
                    CategoryListRoute(
                        onNavigateUp = {
                            navController.navigateUp()
                        },
                        onNavigateToCategoryDetail = { categoryId ->
                            navController.navigate(
                                Screen.CategoryDetailScreen.createRoute(categoryId)
                            )
                        },
                        onNavigateToNewCategory = {
                            navController.navigate(Screen.CategoryDetailScreen.createRoute())
                        }
                    )
                }

                composable(
                    route = Screen.CategoryDetailScreen.route,
                    arguments = listOf(
                        navArgument(Screen.CategoryDetailScreen.CATEGORY_ID) {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        }
                    )
                ) {
                    CategoryDetailRoute(
                        onNavigateUp = {
                            navController.navigateUp()
                        }
                    )
                }

                // Academia (feature-workout)
                composable(route = Screen.WorkoutHubScreen.route) {
                    WorkoutHubRoute(
                        showDiet = featureFlags.isDietEnabled,
                        onNavigateUp = { navController.navigateUp() },
                        onNavigateToWorkout = { workoutId ->
                            navController.navigate(Screen.WorkoutViewScreen.createRoute(workoutId))
                        },
                        onNavigateToDiet = {
                            navController.navigate(Screen.DietViewScreen.route)
                        },
                        onNavigateToBodyMeasurements = {
                            navController.navigate(Screen.BodyMeasurementListScreen.route)
                        },
                        onNavigateToHistory = {
                            navController.navigate(Screen.WorkoutHistoryScreen.route)
                        }
                    )
                }

                composable(route = Screen.WorkoutHistoryScreen.route) {
                    WorkoutHistoryRoute(
                        onNavigateUp = { navController.navigateUp() },
                        onNavigateToWorkout = { workoutId ->
                            navController.navigate(Screen.WorkoutViewScreen.createRoute(workoutId))
                        }
                    )
                }

                composable(route = Screen.DietViewScreen.route) {
                    DietViewRoute(onNavigateUp = { navController.navigateUp() })
                }

                composable(route = Screen.DietDetailScreen.route) {
                    DietDetailRoute(onNavigateUp = { navController.navigateUp() })
                }

                composable(
                    route = Screen.WorkoutViewScreen.route,
                    arguments = listOf(
                        navArgument(Screen.WorkoutViewScreen.WORKOUT_ID) { type = NavType.StringType }
                    )
                ) {
                    WorkoutViewRoute(
                        onNavigateUp = { navController.navigateUp() }
                    )
                }

                composable(route = Screen.BodyMeasurementListScreen.route) {
                    BodyMeasurementListRoute(
                        onNavigateUp = { navController.navigateUp() },
                        onNavigateToDetail = { measurementId ->
                            navController.navigate(
                                Screen.BodyMeasurementDetailScreen.createRoute(measurementId)
                            )
                        }
                    )
                }

                composable(
                    route = Screen.BodyMeasurementDetailScreen.route,
                    arguments = listOf(
                        navArgument(Screen.BodyMeasurementDetailScreen.MEASUREMENT_ID) {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        }
                    )
                ) {
                    BodyMeasurementDetailRoute(
                        onNavigateUp = { navController.navigateUp() }
                    )
                }

                composable(route = Screen.ExerciseListScreen.route) {
                    ExerciseListRoute(
                        onNavigateUp = { navController.navigateUp() },
                        onNavigateToDetail = { exerciseId ->
                            navController.navigate(Screen.ExerciseDetailScreen.createRoute(exerciseId))
                        }
                    )
                }

                composable(
                    route = Screen.ExerciseDetailScreen.route,
                    arguments = listOf(
                        navArgument(Screen.ExerciseDetailScreen.EXERCISE_ID) {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        }
                    )
                ) {
                    ExerciseDetailRoute(
                        onNavigateUp = { navController.navigateUp() }
                    )
                }

                composable(route = Screen.WorkoutListScreen.route) {
                    WorkoutListRoute(
                        onNavigateUp = { navController.navigateUp() },
                        onNavigateToDetail = { workoutId ->
                            navController.navigate(Screen.WorkoutDetailScreen.createRoute(workoutId))
                        }
                    )
                }

                composable(
                    route = Screen.WorkoutDetailScreen.route,
                    arguments = listOf(
                        navArgument(Screen.WorkoutDetailScreen.WORKOUT_ID) {
                            type = NavType.StringType
                            nullable = true
                            defaultValue = null
                        }
                    )
                ) {
                    WorkoutDetailRoute(
                        onNavigateUp = { navController.navigateUp() }
                    )
                }

                composable(route = Screen.QrCodeListScreen.route) {
                    QrCodeListRoute(
                        navController = navController,
                        onNavigateQrCode = { qrCode ->
                            navController.navigate(Screen.QrCodeScreen.createRoute(qrCode))
                        }
                    )
                }

                composable(
                    route = Screen.QrCodeScreen.route,
                    arguments = listOf(
                        navArgument(Screen.QrCodeScreen.QR_CODE_DATA) {
                            type = NavType.StringType
                        }
                    )
                ) { parentEntry ->
                    val qrCodeDataJson =
                        parentEntry.arguments!!.getString(Screen.QrCodeScreen.QR_CODE_DATA)!!
                    val qrCode = com.google.gson.Gson().fromJson(qrCodeDataJson, QrCode::class.java)
                    val viewModel: QrCodeViewModel = hiltViewModel(parentEntry)
                    QrCodeRoute(
                        viewModel = viewModel,
                        navController = navController,
                        qrCode = qrCode
                    )
                }

                accessLogMapRoute(navController)
                muralCommentsRoute(navController)

                composable(route = SharedNfcRoutes.NFC_SCREEN) {
                    NfcRoute(onNavigateUp = { navController.navigateUp() })
                }

                composable(route = Screen.SettingsScreen.route) {
                    SettingsRoute(
                        onNavigateUp = { navController.navigateUp() },
                        onNavigate = { route -> navController.navigate(route) }
                    )
                }

                composable(route = Screen.NotificationsScreen.route) {
                    NotificationsRoute(
                        onNavigateUp = { navController.navigateUp() },
                        showFinancialReports = true,
                    )
                }

                composable(route = Screen.SpotifyConnectionScreen.route) {
                    SpotifyConnectionRoute(onNavigateUp = { navController.navigateUp() })
                }
            }


            // A conta saiu (inclusive pela tela de bloqueio): nenhuma tela de conta logada fica aberta.
            // Só reage à mudança, para não disputar com a navegação normal de login e logout.
            LaunchedEffect(state.isLoggedOut) {
                val route = navController.currentDestination?.route
                if (state.isLoggedOut && route != null &&
                    route != Screen.SplashScreen.route && route != Screen.LoginScreen.route
                ) {
                    navController.navigate(Screen.LoginScreen.route) {
                        popUpTo(navController.graph.id) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            }

            blockedFeature?.let { feature ->
                FeatureDisabledScreen(
                    feature = feature,
                    onBack = {
                        navController.navigate(Screen.HomeScreen.route) {
                            popUpTo(Screen.HomeScreen.route) { inclusive = true }
                            launchSingleTop = true
                        }
                    },
                    modifier = Modifier.padding(innerPadding),
                )
            }
            }
        }
    }
}