package com.skullcreak.darby.ui.chat

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.skullcreak.darby.data.network.WsConnectionStatus
import com.skullcreak.darby.ui.chat.components.ChatComposer
import com.skullcreak.darby.ui.chat.components.ChatTurnItem
import com.skullcreak.darby.ui.chat.components.CommandApprovalDialog
import com.skullcreak.darby.ui.chat.components.SecurityApprovalDialog
import com.skullcreak.darby.ui.theme.StatusConnected
import com.skullcreak.darby.ui.theme.StatusConnecting
import com.skullcreak.darby.ui.theme.StatusOffline
import com.skullcreak.darby.voice.AndroidSpeechToTextController
import com.skullcreak.darby.voice.VoiceInputState
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MeetingChatScreen(
    viewModel: ChatViewModel,
    onNavigateBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()

    val voiceController = remember(context) { AndroidSpeechToTextController(context) }
    var showMicPermissionDialog by remember { mutableStateOf(false) }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            voiceController.startListening()
        } else {
            showMicPermissionDialog = true
        }
    }

    // Bridge voice controller flows into ViewModel
    LaunchedEffect(voiceController) {
        launch {
            voiceController.state.collect { state ->
                viewModel.onVoiceStateChanged(state)
            }
        }
        launch {
            voiceController.finalTranscripts.collect { transcript ->
                viewModel.onVoiceFinalTranscript(transcript)
            }
        }
        launch {
            voiceController.errors.collect { error ->
                viewModel.onVoiceError(error)
            }
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.snackbarMessages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    // Lifecycle safety for SpeechRecognizer & WebSocket
    DisposableEffect(lifecycleOwner, voiceController) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewModel.ensureConnected()
                Lifecycle.Event.ON_STOP -> voiceController.destroy()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            voiceController.destroy()
            viewModel.disconnectWebSocket()
        }
    }

    // Smart auto-scroll while streaming
    val isAtBottom by remember {
        derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount
            if (total == 0) return@derivedStateOf true
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            lastVisible >= total - 2
        }
    }

    val streamingLengthSignature = uiState.turns.lastOrNull()?.let {
        "${it.id}:${it.responseText.length}:${it.reasoningText.length}:${it.toolActivities.size}:${it.consensusVotes.size}"
    } ?: ""

    LaunchedEffect(uiState.turns.size, streamingLengthSignature) {
        if (uiState.turns.isNotEmpty() && isAtBottom) {
            listState.scrollToItem(uiState.turns.lastIndex)
        }
    }

    // Approval Modals
    uiState.pendingCommandApproval?.let { req ->
        CommandApprovalDialog(
            request = req,
            onApprove = { viewModel.respondToCommandApproval(approved = true) },
            onDeny = { viewModel.respondToCommandApproval(approved = false) }
        )
    }

    uiState.pendingSecurityApproval?.let { req ->
        SecurityApprovalDialog(
            request = req,
            onApprove = { viewModel.respondToSecurityApproval(approved = true) },
            onDeny = { viewModel.respondToSecurityApproval(approved = false) }
        )
    }

    if (showMicPermissionDialog) {
        AlertDialog(
            onDismissRequest = { showMicPermissionDialog = false },
            title = { Text("Microphone Access Needed") },
            text = {
                Text(
                    "Gotabot uses your phone's microphone for Android native voice-to-text dictation in team meetings. You can grant Microphone permission in App Settings."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showMicPermissionDialog = false
                        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                            data = Uri.fromParts("package", context.packageName, null)
                        }
                        context.startActivity(intent)
                    }
                ) {
                    Text("Open Settings")
                }
            },
            dismissButton = {
                TextButton(onClick = { showMicPermissionDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    val agentsById = remember(uiState.teamAgents) {
        uiState.teamAgents.associateBy { it.id }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                title = {
                    Column {
                        Text(
                            text = uiState.meeting?.title ?: "Meeting",
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val (statusColor, statusLabel) = when (val ws = uiState.wsStatus) {
                                WsConnectionStatus.Connected -> StatusConnected to "Connected"
                                WsConnectionStatus.Connecting -> StatusConnecting to "Connecting…"
                                is WsConnectionStatus.Reconnecting -> StatusConnecting to "Reconnecting (${ws.attempt})…"
                                is WsConnectionStatus.Error -> StatusOffline to "Offline"
                                WsConnectionStatus.Disconnected -> StatusOffline to "Disconnected"
                            }
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(statusColor)
                            )
                            Text(
                                text = statusLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (uiState.meeting?.isConcluded == true) {
                                Text(
                                    text = "· Concluded",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                        }
                    }
                },
                actions = {
                    if (uiState.wsStatus !is WsConnectionStatus.Connected) {
                        IconButton(onClick = viewModel::reconnectNow) {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = "Reconnect WebSocket"
                            )
                        }
                    }
                }
            )
        },
        bottomBar = {
            ChatComposer(
                draftText = uiState.draftText,
                teamAgents = uiState.teamAgents,
                selectedTargetAgentId = uiState.selectedTargetAgentId,
                voiceState = uiState.voiceState,
                canSend = true,
                onDraftChanged = viewModel::onDraftChanged,
                onSelectTargetAgent = viewModel::onSelectTargetAgent,
                onMicClick = {
                    if (uiState.voiceState is VoiceInputState.Listening) {
                        voiceController.stopListening()
                    } else {
                        val hasPermission = ContextCompat.checkSelfPermission(
                            context,
                            Manifest.permission.RECORD_AUDIO
                        ) == PackageManager.PERMISSION_GRANTED
                        if (hasPermission) {
                            voiceController.startListening()
                        } else {
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    }
                },
                onSendClick = {
                    if (uiState.voiceState is VoiceInputState.Listening) {
                        voiceController.stopListening()
                    }
                    viewModel.sendCurrentDraft()
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                if (uiState.meeting?.isConcluded == true) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "This meeting was marked concluded. Sending a new message may continue the thread on Gotabot.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        )
                    }
                }

                if (!uiState.errorBanner.isNullOrBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.dismissErrorBanner() }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = uiState.errorBanner.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Dismiss",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    when {
                        uiState.isLoadingHistory && uiState.turns.isEmpty() -> {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator()
                            }
                        }
                        uiState.turns.isEmpty() -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(32.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Text(
                                    text = "Ready when you are",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Type a message or tap the microphone to dictate to your team.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        else -> {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(
                                    horizontal = 14.dp,
                                    vertical = 12.dp
                                ),
                                verticalArrangement = Arrangement.spacedBy(16.dp)
                            ) {
                                items(uiState.turns, key = { it.id }) { turn ->
                                    ChatTurnItem(
                                        turn = turn,
                                        agentsById = agentsById,
                                        teamAgents = uiState.teamAgents,
                                        onSubmitConsensus = { vote ->
                                            viewModel.submitConsensusToConversation(turn, vote)
                                        }
                                    )
                                }
                            }
                        }
                    }

                    // Jump-to-bottom button when scrolled up
                    androidx.compose.animation.AnimatedVisibility(
                        visible = !isAtBottom && uiState.turns.isNotEmpty(),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(14.dp)
                    ) {
                        SmallFloatingActionButton(
                            onClick = {
                                coroutineScope.launch {
                                    listState.animateScrollToItem(uiState.turns.lastIndex)
                                }
                            },
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ArrowDownward,
                                contentDescription = "Jump to bottom"
                            )
                        }
                    }
                }
            }
        }
    }
}
