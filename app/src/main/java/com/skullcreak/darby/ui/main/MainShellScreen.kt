package com.skullcreak.darby.ui.main

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.ViewKanban
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.skullcreak.darby.R
import com.skullcreak.darby.data.model.AgentDto
import com.skullcreak.darby.data.model.TeamDto
import com.skullcreak.darby.ui.theme.StatusConnected
import com.skullcreak.darby.ui.theme.StatusConnecting
import com.skullcreak.darby.ui.theme.StatusOffline

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainShellScreen(
    sessionViewModel: AppSessionViewModel,
    onOpenSettings: () -> Unit,
    meetingsContent: @Composable (team: TeamDto, agents: List<AgentDto>) -> Unit,
    boardContent: @Composable (team: TeamDto, agents: List<AgentDto>) -> Unit
) {
    val uiState by sessionViewModel.uiState.collectAsStateWithLifecycle()
    var selectedTabIndex by rememberSaveable { mutableIntStateOf(0) }
    var showTeamSwitcher by rememberSaveable { mutableStateOf(false) }

    if (showTeamSwitcher) {
        TeamSwitcherSheet(
            teams = uiState.teams,
            selectedTeamId = uiState.selectedTeam?.id,
            onSelectTeam = { sessionViewModel.selectTeam(it) },
            onDismiss = { showTeamSwitcher = false }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    val activeTeam = uiState.selectedTeam
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable(
                                enabled = uiState.teams.isNotEmpty(),
                                role = Role.Button,
                                onClickLabel = "Switch team"
                            ) {
                                showTeamSwitcher = true
                            }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_gotabot_logo),
                                contentDescription = "Gotabot",
                                modifier = Modifier.size(26.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            val dotColor = when (uiState.connectivity) {
                                ServerConnectivity.CONNECTED -> StatusConnected
                                ServerConnectivity.CONNECTING -> StatusConnecting
                                ServerConnectivity.OFFLINE -> StatusOffline
                            }
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(dotColor)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = activeTeam?.name ?: "Gotabot",
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (uiState.teams.isNotEmpty()) {
                                Spacer(modifier = Modifier.width(2.dp))
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowDown,
                                    contentDescription = "Switch team",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                },
                actions = {
                    if (uiState.connectivity == ServerConnectivity.OFFLINE) {
                        IconButton(onClick = sessionViewModel::loadTeams) {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = "Reconnect"
                            )
                        }
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = "Settings"
                        )
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = selectedTabIndex == 0,
                    onClick = { selectedTabIndex = 0 },
                    icon = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.Chat,
                            contentDescription = "Meetings"
                        )
                    },
                    label = { Text("Meetings") }
                )
                NavigationBarItem(
                    selected = selectedTabIndex == 1,
                    onClick = { selectedTabIndex = 1 },
                    icon = {
                        Icon(
                            imageVector = Icons.Outlined.ViewKanban,
                            contentDescription = "Board"
                        )
                    },
                    label = { Text("Board") }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val activeTeam = uiState.selectedTeam
            when {
                uiState.isLoadingTeams && activeTeam == null -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
                uiState.errorMessage != null && activeTeam == null -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = "Unable to connect to Gotabot",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = uiState.errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button(onClick = sessionViewModel::loadTeams) {
                                Text("Retry")
                            }
                            Button(onClick = onOpenSettings) {
                                Text("Settings")
                            }
                        }
                    }
                }
                activeTeam == null -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Groups,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(52.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "No Teams Configured",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Create a team in your Gotabot desktop web UI, then refresh here.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(onClick = sessionViewModel::loadTeams) {
                            Text("Refresh")
                        }
                    }
                }
                else -> {
                    if (selectedTabIndex == 0) {
                        meetingsContent(activeTeam, uiState.teamAgents)
                    } else {
                        boardContent(activeTeam, uiState.teamAgents)
                    }
                }
            }
        }
    }
}
