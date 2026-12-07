package io.luoijin.ruo.ui

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import io.luoijin.ruo.core.ui.theme.RuoTheme
import io.luoijin.ruo.ui.auth.AuthViewModel
import io.luoijin.ruo.ui.auth.SignInScreen
import io.luoijin.ruo.ui.auth.VerifyCodeScreen
import io.luoijin.ruo.ui.chat.ChatIntent
import io.luoijin.ruo.ui.chat.ChatScreen
import io.luoijin.ruo.ui.chat.ChatViewModel
import io.luoijin.ruo.ui.history.HistoryScreen
import io.luoijin.ruo.ui.history.HistoryViewModel
import io.luoijin.ruo.ui.settings.ResponseLanguageSettingsScreen
import io.luoijin.ruo.ui.settings.SettingsScreen
import io.luoijin.ruo.ui.settings.SettingsViewModel
import io.luoijin.ruo.ui.settings.ThemeSettingsScreen
import io.luoijin.ruo.ui.settings.UiLanguageSettingsScreen
import kotlinx.serialization.Serializable

@Serializable
private data object SignInRoute

@Serializable
private data class VerifyRoute(val email: String)

@Serializable
private data class ChatRoute(val conversationId: String? = null)

@Serializable
private data object HistoryRoute

@Serializable
private data object SettingsRoute

@Serializable
private data object ThemeRoute

@Serializable
private data object ResponseLanguageRoute

@Serializable
private data object UiLanguageRoute

@Composable
fun RuoNavigation(
    hasSession: Boolean,
    viewModelFactory: RuoAppViewModelFactory,
) {
    val navController = rememberNavController()
    val startDestination: Any = remember { if (hasSession) ChatRoute() else SignInRoute }
    val motion = RuoTheme.motion
    val enterMs = motion.duration(motion.screenEnterMs)
    val popMs = motion.duration(motion.screenPopMs)

    NavHost(
        navController = navController,
        startDestination = startDestination,
        enterTransition = {
            if (motion.reduceMotion) {
                fadeIn(tween(enterMs))
            } else {
                slideInHorizontally(tween(enterMs)) { (it * 0.28f).toInt() } + fadeIn(tween(enterMs))
            }
        },
        exitTransition = { fadeOut(tween(popMs)) },
        popEnterTransition = { fadeIn(tween(popMs)) },
        popExitTransition = {
            if (motion.reduceMotion) {
                fadeOut(tween(popMs))
            } else {
                slideOutHorizontally(tween(popMs)) { (it * 0.28f).toInt() } + fadeOut(tween(popMs))
            }
        },
    ) {
        composable<SignInRoute> {
            val authVm: AuthViewModel = viewModel(factory = viewModelFactory)
            SignInScreen(
                viewModel = authVm,
                onNavigateToVerify = { email -> navController.navigate(VerifyRoute(email)) },
                onSignedIn = {
                    navController.navigate(ChatRoute()) {
                        popUpTo(SignInRoute) { inclusive = true }
                    }
                },
            )
        }

        composable<VerifyRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<VerifyRoute>()
            val parentEntry = remember(backStackEntry) {
                runCatching { navController.getBackStackEntry(SignInRoute) }.getOrNull() ?: backStackEntry
            }
            val authVm: AuthViewModel = viewModel(viewModelStoreOwner = parentEntry, factory = viewModelFactory)
            VerifyCodeScreen(
                email = route.email,
                viewModel = authVm,
                onBack = { navController.popBackStack() },
                onSignedIn = {
                    navController.navigate(ChatRoute()) {
                        popUpTo(SignInRoute) { inclusive = true }
                    }
                },
            )
        }

        composable<ChatRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<ChatRoute>()
            val chatVm: ChatViewModel = viewModel(factory = viewModelFactory)
            ChatScreen(
                viewModel = chatVm,
                initialConversationId = route.conversationId,
                onOpenHistory = { navController.navigate(HistoryRoute) },
                onOpenSettings = { navController.navigate(SettingsRoute) },
                onSignedOut = {
                    navController.navigate(SignInRoute) {
                        popUpTo(0) { inclusive = true }
                    }
                },
            )
        }

        composable<HistoryRoute> {
            val historyVm: HistoryViewModel = viewModel(factory = viewModelFactory)
            val chatEntry = remember {
                runCatching { navController.getBackStackEntry<ChatRoute>() }.getOrNull()
            }
            val chatVm: ChatViewModel? = chatEntry?.let { viewModel(viewModelStoreOwner = it, factory = viewModelFactory) }
            HistoryScreen(
                viewModel = historyVm,
                onBack = { navController.popBackStack() },
                onOpenConversation = { conversationId ->
                    chatVm?.onIntent(ChatIntent.OpenConversation(conversationId))
                    navController.popBackStack()
                },
            )
        }

        composable<SettingsRoute> {
            val settingsVm: SettingsViewModel = viewModel(factory = viewModelFactory)
            SettingsScreen(
                viewModel = settingsVm,
                onBack = { navController.popBackStack() },
                onOpenTheme = { navController.navigate(ThemeRoute) },
                onOpenResponseLanguage = { navController.navigate(ResponseLanguageRoute) },
                onOpenAppLanguage = { navController.navigate(UiLanguageRoute) },
                onSignedOut = {
                    navController.navigate(SignInRoute) {
                        popUpTo(0) { inclusive = true }
                    }
                },
            )
        }

        composable<ThemeRoute> { backStackEntry ->
            val parentEntry = remember(backStackEntry) {
                runCatching { navController.getBackStackEntry(SettingsRoute) }.getOrNull() ?: backStackEntry
            }
            val settingsVm: SettingsViewModel = viewModel(viewModelStoreOwner = parentEntry, factory = viewModelFactory)
            ThemeSettingsScreen(
                viewModel = settingsVm,
                onBack = { navController.popBackStack() },
            )
        }

        composable<ResponseLanguageRoute> { backStackEntry ->
            val parentEntry = remember(backStackEntry) {
                runCatching { navController.getBackStackEntry(SettingsRoute) }.getOrNull() ?: backStackEntry
            }
            val settingsVm: SettingsViewModel = viewModel(viewModelStoreOwner = parentEntry, factory = viewModelFactory)
            ResponseLanguageSettingsScreen(
                viewModel = settingsVm,
                onBack = { navController.popBackStack() },
            )
        }

        composable<UiLanguageRoute> { backStackEntry ->
            val parentEntry = remember(backStackEntry) {
                runCatching { navController.getBackStackEntry(SettingsRoute) }.getOrNull() ?: backStackEntry
            }
            val settingsVm: SettingsViewModel = viewModel(viewModelStoreOwner = parentEntry, factory = viewModelFactory)
            UiLanguageSettingsScreen(
                viewModel = settingsVm,
                onBack = { navController.popBackStack() },
            )
        }
    }
}
