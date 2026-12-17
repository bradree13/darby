package com.skullcreak.darby.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.skullcreak.darby.di.AppContainer
import com.skullcreak.darby.ui.board.TaskBoardScreen
import com.skullcreak.darby.ui.board.TaskBoardViewModel
import com.skullcreak.darby.ui.chat.ChatViewModel
import com.skullcreak.darby.ui.chat.MeetingChatScreen
import com.skullcreak.darby.ui.connect.ConnectScreen
import com.skullcreak.darby.ui.connect.ConnectViewModel
import com.skullcreak.darby.ui.main.AppSessionViewModel
import com.skullcreak.darby.ui.main.MainShellScreen
import com.skullcreak.darby.ui.meetings.MeetingsListScreen
import com.skullcreak.darby.ui.meetings.MeetingsViewModel
import com.skullcreak.darby.ui.settings.SettingsScreen
import com.skullcreak.darby.ui.settings.SettingsViewModel
import kotlinx.serialization.Serializable

@Serializable
data class ConnectRoute(val sessionExpired: Boolean = false)

@Serializable
data object MainShellRoute

@Serializable
data class MeetingChatRoute(
    val teamId: String,
    val meetingId: String,
    val meetingTitle: String,
    val concludedAt: String? = null
)

@Serializable
data object SettingsRoute

@Composable
fun DarbyNavHost(appContainer: AppContainer) {
    val navController = rememberNavController()
    val isConfigured = appContainer.securePreferences.configFlow.value.isConfigured
    val startDestination: Any = if (isConfigured) MainShellRoute else ConnectRoute()

    // Redirect cleanly to re-authenticate if any request hits HTTP 401
    LaunchedEffect(appContainer.sessionRepository) {
        appContainer.sessionRepository.sessionExpired.collect {
            appContainer.meetingRepository.disconnectWebSocket()
            navController.navigate(ConnectRoute(sessionExpired = true)) {
                popUpTo(0) { inclusive = true }
                launchSingleTop = true
            }
        }
    }

    NavHost(
        navController = navController,
        startDestination = startDestination
    ) {
        composable<ConnectRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<ConnectRoute>()
            val notice = if (route.sessionExpired) {
                "Your session expired (HTTP 401). Please sign in again."
            } else {
                null
            }
            val vm: ConnectViewModel = viewModel(
                factory = ConnectViewModel.Factory(
                    sessionRepository = appContainer.sessionRepository,
                    initialNotice = notice
                )
            )
            ConnectScreen(
                viewModel = vm,
                onConnected = {
                    navController.navigate(MainShellRoute) {
                        popUpTo(0) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            )
        }

        composable<MainShellRoute> {
            val sessionVm: AppSessionViewModel = viewModel(
                factory = AppSessionViewModel.Factory(appContainer.teamRepository)
            )
            val meetingsVm: MeetingsViewModel = viewModel(
                factory = MeetingsViewModel.Factory(appContainer.meetingRepository)
            )
            val boardVm: TaskBoardViewModel = viewModel(
                factory = TaskBoardViewModel.Factory(appContainer.taskRepository)
            )

            MainShellScreen(
                sessionViewModel = sessionVm,
                onOpenSettings = {
                    navController.navigate(SettingsRoute)
                },
                meetingsContent = { team, _ ->
                    MeetingsListScreen(
                        team = team,
                        viewModel = meetingsVm,
                        onOpenMeeting = { meeting ->
                            navController.navigate(
                                MeetingChatRoute(
                                    teamId = team.id,
                                    meetingId = meeting.id,
                                    meetingTitle = meeting.title,
                                    concludedAt = meeting.concludedAt
                                )
                            )
                        }
                    )
                },
                boardContent = { team, agents ->
                    TaskBoardScreen(
                        team = team,
                        agents = agents,
                        viewModel = boardVm
                    )
                }
            )
        }

        composable<MeetingChatRoute> { backStackEntry ->
            val route = backStackEntry.toRoute<MeetingChatRoute>()
            val chatVm: ChatViewModel = viewModel(
                factory = ChatViewModel.Factory(
                    teamId = route.teamId,
                    meetingId = route.meetingId,
                    initialMeetingTitle = route.meetingTitle,
                    initialConcludedAt = route.concludedAt,
                    meetingRepository = appContainer.meetingRepository,
                    teamRepository = appContainer.teamRepository
                )
            )
            MeetingChatScreen(
                viewModel = chatVm,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable<SettingsRoute> {
            val settingsVm: SettingsViewModel = viewModel(
                factory = SettingsViewModel.Factory(appContainer.sessionRepository)
            )
            SettingsScreen(
                viewModel = settingsVm,
                onNavigateBack = { navController.popBackStack() },
                onSignedOut = {
                    appContainer.meetingRepository.disconnectWebSocket()
                    navController.navigate(ConnectRoute()) {
                        popUpTo(0) { inclusive = true }
                        launchSingleTop = true
                    }
                }
            )
        }
    }
}
