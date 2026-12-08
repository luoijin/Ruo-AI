package io.luoijin.ruo.ui.chat

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.luoijin.ruo.R
import io.luoijin.ruo.core.rustbridge.ConversationSummary
import io.luoijin.ruo.core.rustbridge.LocalMessageStatus
import io.luoijin.ruo.core.rustbridge.MessageRole
import io.luoijin.ruo.core.ui.components.RuoBottomSheet
import io.luoijin.ruo.core.ui.components.RuoChip
import io.luoijin.ruo.core.ui.components.RuoConfirmDialog
import io.luoijin.ruo.core.ui.components.RuoEmptyState
import io.luoijin.ruo.core.ui.components.RuoIcon
import io.luoijin.ruo.core.ui.components.RuoIcons
import io.luoijin.ruo.core.ui.components.RuoMarkdownText
import io.luoijin.ruo.core.ui.components.RuoPrimaryButton
import io.luoijin.ruo.core.ui.components.RuoRoundIconButton
import io.luoijin.ruo.core.ui.components.RuoSecondaryButton
import io.luoijin.ruo.core.ui.components.RuoSnackbar
import io.luoijin.ruo.core.ui.components.RuoTextField
import io.luoijin.ruo.core.ui.components.RuoTypingDots
import io.luoijin.ruo.core.ui.theme.RuoTheme
import io.luoijin.ruo.core.ui.theme.ruoElevatedSurface
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

private const val DRAWER_DEFAULT_CHATS = 9

@Composable
fun ChatScreen(
    viewModel: ChatViewModel,
    initialConversationId: String?,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenPrivacyPolicy: () -> Unit,
    onSignedOut: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val context = LocalContext.current
    val clipboard = remember(context) { context.getSystemService(ClipboardManager::class.java) }
    var snackbarRes by remember { mutableStateOf<Int?>(null) }
    var attachmentPreview by remember { mutableStateOf<ChatAttachmentUi?>(null) }
    var pendingSaveDocument by remember { mutableStateOf<ChatEffect.SaveDocument?>(null) }
    var renameTarget by remember { mutableStateOf<ConversationSummary?>(null) }
    var renameDraft by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<ConversationSummary?>(null) }
    val solvePromptText = stringResource(R.string.show_full_solution_prompt)
    val latestMessageIndex by rememberUpdatedState(state.messages.lastIndex)

    val saveDocumentLauncher = rememberLauncherForActivityResult(
        contract = SaveDocumentContract(),
    ) { uri ->
        val pending = pendingSaveDocument
        pendingSaveDocument = null
        if (uri != null && pending != null) {
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        val output = context.contentResolver.openOutputStream(uri, "w")
                            ?: throw IOException("Could not open destination")
                        output.use { it.write(pending.bytes) }
                    }
                    snackbarRes = R.string.attachment_saved
                } catch (error: IOException) {
                    snackbarRes = R.string.export_failed
                } catch (error: SecurityException) {
                    snackbarRes = R.string.export_failed
                }
            }
        }
    }

    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
    ) { success ->
        val uri = pendingCameraUri
        pendingCameraUri = null
        if (success && uri != null) {
            viewModel.onIntent(ChatIntent.AttachMedia(uri, isImage = true))
        }
    }
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 5),
    ) { uris ->
        uris.forEach { uri ->
            viewModel.onIntent(ChatIntent.AttachMedia(uri, isImage = true))
        }
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.onIntent(ChatIntent.AttachMedia(uri, isImage = false))
        }
    }

    var activeRecorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var activeAudioFile by remember { mutableStateOf<File?>(null) }

    fun stopAndTranscribe() {
        val recorder = activeRecorder
        val file = activeAudioFile
        activeRecorder = null
        activeAudioFile = null
        runCatching { recorder?.stop() }
        runCatching { recorder?.release() }
        if (file != null && file.exists() && file.length() > 0L) {
            viewModel.onIntent(ChatIntent.TranscribeAudio(file, "audio/mp4"))
        } else {
            runCatching { file?.delete() }
            viewModel.onIntent(ChatIntent.SetRecordingAudio(false))
        }
    }

    fun startRecording() {
        val outFile = File(context.cacheDir, "voice_${System.currentTimeMillis()}.m4a")
        val recorder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        try {
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC)
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            recorder.setAudioSamplingRate(16_000)
            recorder.setAudioEncodingBitRate(64_000)
            recorder.setOutputFile(outFile.absolutePath)
            recorder.prepare()
            recorder.start()
            activeRecorder = recorder
            activeAudioFile = outFile
            viewModel.onIntent(ChatIntent.SetRecordingAudio(true))
        } catch (_: Exception) {
            runCatching { recorder.release() }
            runCatching { outFile.delete() }
            viewModel.onIntent(ChatIntent.SetRecordingAudio(false))
            viewModel.onIntent(ChatIntent.ShowErrorMessage(R.string.transcribe_failed))
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            startRecording()
        } else {
            viewModel.onIntent(ChatIntent.ShowErrorMessage(R.string.mic_permission_denied))
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { activeRecorder?.stop() }
            runCatching { activeRecorder?.release() }
            activeRecorder = null
            runCatching { activeAudioFile?.delete() }
            activeAudioFile = null
        }
    }

    LaunchedEffect(initialConversationId) {
        if (initialConversationId != null) {
            viewModel.onIntent(ChatIntent.OpenConversation(initialConversationId))
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                ChatEffect.ScrollToBottom -> {
                    if (latestMessageIndex >= 0) {
                        listState.animateScrollToItem(latestMessageIndex)
                    }
                }
                ChatEffect.SignedOut -> onSignedOut()
                is ChatEffect.ShowMessage -> snackbarRes = effect.messageRes
                is ChatEffect.CopyText -> {
                    clipboard?.setPrimaryClip(ClipData.newPlainText("ruo", effect.text))
                    snackbarRes = R.string.copied_to_clipboard
                }
                is ChatEffect.SaveDocument -> {
                    pendingSaveDocument = effect
                    saveDocumentLauncher.launch(
                        SaveDocumentRequest(effect.filename, effect.mimeType),
                    )
                }
            }
        }
    }

    LaunchedEffect(state.conversationId, state.isLoadingConversation, state.messages.size) {
        if (!state.isLoadingConversation && state.messages.isNotEmpty()) {
            listState.scrollToItem(state.messages.lastIndex)
        }
    }

    LaunchedEffect(snackbarRes) {
        if (snackbarRes != null) {
            delay(2_000)
            snackbarRes = null
        }
    }

    BackHandler(enabled = drawerState.isOpen) {
        scope.launch { drawerState.close() }
    }

    val showScrollToBottom by remember {
        derivedStateOf {
            state.messages.isNotEmpty() && listState.canScrollForward
        }
    }

    if (renameTarget != null) {
        val target = requireNotNull(renameTarget)
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            shape = RuoTheme.shapes.dialog,
            containerColor = RuoTheme.colors.surface,
            title = {
                Text(
                    text = stringResource(R.string.rename_dialog_title),
                    style = RuoTheme.typography.sectionTitle,
                    color = RuoTheme.colors.ink,
                )
            },
            text = {
                RuoTextField(
                    value = renameDraft,
                    onValueChange = { renameDraft = it },
                    placeholder = stringResource(R.string.rename_placeholder),
                )
            },
            confirmButton = {
                RuoPrimaryButton(
                    text = stringResource(R.string.save),
                    enabled = renameDraft.isNotBlank(),
                    onClick = {
                        viewModel.onIntent(ChatIntent.RenameConversation(target.id, renameDraft))
                        renameTarget = null
                    },
                )
            },
            dismissButton = {
                RuoSecondaryButton(
                    text = stringResource(R.string.cancel),
                    onClick = { renameTarget = null },
                )
            },
        )
    }

    if (deleteTarget != null) {
        val target = requireNotNull(deleteTarget)
        RuoConfirmDialog(
            title = stringResource(R.string.delete_chat_dialog_title),
            message = stringResource(R.string.delete_chat_dialog_message, target.title),
            confirmText = stringResource(R.string.action_delete),
            dismissText = stringResource(R.string.cancel),
            isDestructive = true,
            onConfirm = {
                viewModel.onIntent(ChatIntent.DeleteConversation(target.id))
                deleteTarget = null
            },
            onDismiss = { deleteTarget = null },
        )
    }

    attachmentPreview?.let { attachment ->
        ChatAttachmentViewer(
            attachment = attachment,
            viewModel = viewModel,
            onClose = { attachmentPreview = null },
            onDownload = {
                viewModel.onIntent(
                    ChatIntent.DownloadAttachment(
                        attachment.attachmentId,
                        attachment.cacheId,
                        attachment.name,
                        attachment.mimeType,
                    ),
                )
            },
            onCopyText = {
                viewModel.onIntent(ChatIntent.ExportAttachment(attachment.attachmentId, "txt"))
            },
            onExportPdf = {
                viewModel.onIntent(ChatIntent.ExportAttachment(attachment.attachmentId, "pdf"))
            },
        )
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        scrimColor = RuoTheme.colors.scrim,
        drawerContent = {
            RuoDrawerContent(
                conversations = state.conversations,
                activeConversationId = state.conversationId,
                userEmail = state.userEmail,
                onOpenSearch = {
                    scope.launch { drawerState.close() }
                    onOpenSearch()
                },
                onOpenSettings = {
                    scope.launch { drawerState.close() }
                    onOpenSettings()
                },
                onSelectConversation = { id ->
                    scope.launch { drawerState.close() }
                    viewModel.onIntent(ChatIntent.OpenConversation(id))
                },
                onRenameConversation = { conv ->
                    renameDraft = conv.title
                    renameTarget = conv
                },
                onDeleteConversation = { conv ->
                    deleteTarget = conv
                },
                onNewChat = {
                    scope.launch { drawerState.close() }
                    viewModel.onIntent(ChatIntent.NewChat)
                },
            )
        },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(RuoTheme.colors.canvas),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding(),
            ) {
                ChatTopBar(
                    title = state.conversationTitle,
                    studyModeEnabled = state.studyModeEnabled,
                    onOpenDrawer = { scope.launch { drawerState.open() } },
                    onToggleStudyMode = { viewModel.onIntent(ChatIntent.ToggleStudyMode) },
                )

                if (state.isOffline) {
                    OfflineBanner(modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp))
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    if (state.isLoadingConversation) {
                        CircularProgressIndicator(
                            modifier = Modifier.align(Alignment.Center),
                            color = RuoTheme.colors.ink,
                        )
                    } else if (state.messages.isEmpty()) {
                        RuoEmptyState(
                            title = stringResource(R.string.empty_greeting),
                            modifier = Modifier.align(Alignment.Center),
                        )
                    } else {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                start = RuoTheme.spacing.screenPadding,
                                end = RuoTheme.spacing.screenPadding,
                                top = 8.dp,
                                bottom = 88.dp,
                            ),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            items(
                                items = state.messages,
                                key = { it.stableKey },
                            ) { msg ->
                                ChatMessageRow(
                                    message = msg,
                                    viewModel = viewModel,
                                    canAct = !state.isStreaming,
                                    onCopyText = { text ->
                                        clipboard?.setPrimaryClip(ClipData.newPlainText("ruo", text))
                                        snackbarRes = R.string.copied_to_clipboard
                                    },
                                    onRetry = { viewModel.onIntent(ChatIntent.RetryMessage(msg.clientMsgId)) },
                                    onRegenerate = {
                                        viewModel.onIntent(ChatIntent.RegenerateReply(msg.clientMsgId))
                                    },
                                    onEditUserMessage = {
                                        viewModel.onIntent(ChatIntent.StartEditMessage(msg))
                                    },
                                    onRequestFullSolution = {
                                        viewModel.onIntent(ChatIntent.RequestFullSolution(solvePromptText))
                                    },
                                    onOpenAttachment = { attachmentPreview = it },
                                )
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(56.dp)
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        RuoTheme.colors.canvas.copy(alpha = 0f),
                                        RuoTheme.colors.canvas,
                                    ),
                                ),
                            ),
                    )

                    androidx.compose.animation.AnimatedVisibility(
                        visible = showScrollToBottom,
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 16.dp, bottom = 16.dp),
                    ) {
                        RuoRoundIconButton(
                            iconRes = RuoIcons.ChevronDown,
                            contentDescription = stringResource(R.string.cd_scroll_to_bottom),
                            visualSize = 40.dp,
                            iconSize = 20.dp,
                            onClick = {
                                scope.launch {
                                    if (state.messages.isNotEmpty()) {
                                        listState.animateScrollToItem(state.messages.lastIndex)
                                    }
                                }
                            },
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding(),
                ) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        RuoTheme.colors.canvas.copy(alpha = 0f),
                                        RuoTheme.colors.canvas,
                                    ),
                                ),
                            ),
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (snackbarRes != null) {
                            RuoSnackbar(
                                message = stringResource(requireNotNull(snackbarRes)),
                                modifier = Modifier.padding(bottom = 10.dp),
                            )
                        }
                        if (state.isEditingMessage) {
                            EditingBanner(
                                onCancel = { viewModel.onIntent(ChatIntent.CancelEditMessage) },
                                modifier = Modifier.padding(bottom = 8.dp),
                            )
                        }
                        FloatingComposer(
                            text = state.composerText,
                            pendingAttachments = state.pendingAttachments,
                            viewModel = viewModel,
                            isStreaming = state.isStreaming,
                            isRecordingAudio = state.isRecordingAudio,
                            isTranscribingAudio = state.isTranscribingAudio,
                            onTextChange = { viewModel.onIntent(ChatIntent.ComposerTextChanged(it)) },
                            onRemoveAttachment = { viewModel.onIntent(ChatIntent.RemoveAttachment(it)) },
                            onCameraClick = {
                                if (state.privacyNoticeAccepted) {
                                    val captureDir = File(context.cacheDir, "captures").apply { mkdirs() }
                                    val captureFile = File(captureDir, "capture_${System.currentTimeMillis()}.jpg")
                                    val uri = FileProvider.getUriForFile(
                                        context,
                                        "${context.packageName}.fileprovider",
                                        captureFile,
                                    )
                                    pendingCameraUri = uri
                                    takePictureLauncher.launch(uri)
                                } else {
                                    viewModel.onIntent(ChatIntent.RequestPrivacyNotice)
                                }
                            },
                            onPhotosClick = {
                                if (state.privacyNoticeAccepted) {
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                    )
                                } else {
                                    viewModel.onIntent(ChatIntent.RequestPrivacyNotice)
                                }
                            },
                            onFilesClick = {
                                if (state.privacyNoticeAccepted) {
                                    filePickerLauncher.launch(
                                        arrayOf(
                                            "application/pdf",
                                            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                            "text/plain",
                                            "text/csv",
                                            "image/*",
                                        ),
                                    )
                                } else {
                                    viewModel.onIntent(ChatIntent.RequestPrivacyNotice)
                                }
                            },
                            onMicClick = {
                                if (state.isRecordingAudio) {
                                    stopAndTranscribe()
                                } else if (!state.privacyNoticeAccepted) {
                                    viewModel.onIntent(ChatIntent.RequestPrivacyNotice)
                                } else if (
                                    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                                    PackageManager.PERMISSION_GRANTED
                                ) {
                                    startRecording()
                                } else {
                                    micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                            onSend = { viewModel.onIntent(ChatIntent.SendMessage) },
                            onStop = { viewModel.onIntent(ChatIntent.StopStreaming) },
                        )
                    }
                }
            }
            if (state.showPrivacyNoticeSheet) {
                RuoBottomSheet(
                    onDismissRequest = { viewModel.onIntent(ChatIntent.DismissPrivacyNotice) },
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = RuoTheme.spacing.screenPadding)
                            .padding(bottom = 24.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.privacy_sheet_title),
                            style = RuoTheme.typography.screenTitle,
                            color = RuoTheme.colors.ink,
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = stringResource(R.string.privacy_notice_body),
                            style = RuoTheme.typography.body,
                            color = RuoTheme.colors.inkSoft,
                        )
                        Spacer(modifier = Modifier.height(20.dp))
                        RuoSecondaryButton(
                            text = stringResource(R.string.privacy_sheet_more),
                            onClick = onOpenPrivacyPolicy,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        RuoPrimaryButton(
                            text = stringResource(R.string.privacy_sheet_accept),
                            onClick = { viewModel.onIntent(ChatIntent.AcceptPrivacyNotice) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatTopBar(
    title: String?,
    studyModeEnabled: Boolean,
    onOpenDrawer: () -> Unit,
    onToggleStudyMode: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(RuoTheme.colors.canvas)
            .statusBarsPadding()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RuoRoundIconButton(
            iconRes = RuoIcons.Menu,
            contentDescription = stringResource(R.string.cd_open_drawer),
            onClick = onOpenDrawer,
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (!title.isNullOrBlank()) {
                Text(
                    text = title,
                    style = RuoTheme.typography.rowTitle,
                    color = RuoTheme.colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        RuoChip(
            label = stringResource(R.string.study_pill_label),
            selected = studyModeEnabled,
            leadingIcon = RuoIcons.Study,
            onClick = onToggleStudyMode,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ChatMessageRow(
    message: ChatMessageUi,
    viewModel: ChatViewModel,
    canAct: Boolean,
    onOpenAttachment: (ChatAttachmentUi) -> Unit,
    onCopyText: (String) -> Unit,
    onRetry: () -> Unit,
    onRegenerate: () -> Unit,
    onEditUserMessage: () -> Unit,
    onRequestFullSolution: () -> Unit,
) {
    val colors = RuoTheme.colors
    if (message.role == MessageRole.USER) {
        var showMenu by remember { mutableStateOf(false) }
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.End,
        ) {
            if (message.attachments.isNotEmpty()) {
                message.attachments.forEach { att ->
                    ChatAttachmentPreview(
                        attachment = att,
                        viewModel = viewModel,
                        onOpen = { onOpenAttachment(att) },
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                Box {
                Box(
                    modifier = Modifier
                        .widthIn(max = 300.dp)
                        .clip(RuoTheme.shapes.userBubble)
                        .background(colors.ink, RuoTheme.shapes.userBubble)
                        .combinedClickable(
                            onClick = {},
                            onLongClick = { showMenu = true },
                        )
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    Text(
                        text = message.contentMd,
                        style = RuoTheme.typography.bodyLarge,
                        color = colors.onInk,
                    )
                }
                DropdownMenu(
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false },
                    containerColor = colors.surface,
                ) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = stringResource(R.string.action_copy),
                                style = RuoTheme.typography.body,
                                color = colors.ink,
                            )
                        },
                        leadingIcon = {
                            RuoIcon(resId = RuoIcons.Copy, contentDescription = null, size = 18.dp)
                        },
                        onClick = {
                            showMenu = false
                            onCopyText(message.contentMd)
                        },
                    )
                    if (canAct) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(R.string.action_edit_resend),
                                    style = RuoTheme.typography.body,
                                    color = colors.ink,
                                )
                            },
                            leadingIcon = {
                                RuoIcon(resId = RuoIcons.Rename, contentDescription = null, size = 18.dp)
                            },
                            onClick = {
                                showMenu = false
                                onEditUserMessage()
                            },
                        )
                    }
                }
            }
        }
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .semantics {
                    if (!message.isStreaming && message.contentMd.isNotBlank()) {
                        liveRegion = LiveRegionMode.Polite
                    }
                },
        ) {
            if (message.studyStep != null) {
                StudyStepBadge(step = message.studyStep)
                Spacer(modifier = Modifier.height(8.dp))
            }
            if (message.isWaiting && message.contentMd.isEmpty()) {
                RuoTypingDots(label = stringResource(R.string.waiting_for_model))
            } else if (message.contentMd.isNotEmpty()) {
                RuoMarkdownText(
                    markdown = message.contentMd,
                    copyCodeContentDescription = stringResource(R.string.cd_copy_code),
                    onCopyCode = onCopyText,
                )
            }

            if (message.status == LocalMessageStatus.CANCELLED && !message.isStreaming) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.stopped_label),
                    style = RuoTheme.typography.caption,
                    color = colors.inkSoft,
                )
            }

            if (message.errorRes != null) {
                Spacer(modifier = Modifier.height(8.dp))
                val errMsg = if (message.errorRetryAfterSec != null) {
                    stringResource(message.errorRes, message.errorRetryAfterSec)
                } else {
                    stringResource(message.errorRes)
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    RuoIcon(
                        resId = RuoIcons.Alert,
                        contentDescription = null,
                        size = 18.dp,
                        tint = colors.inkSoft,
                    )
                    Text(
                        text = errMsg,
                        style = RuoTheme.typography.body,
                        color = colors.inkSoft,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (message.canRetry) {
                    Spacer(modifier = Modifier.height(8.dp))
                    RuoSecondaryButton(
                        text = stringResource(R.string.retry),
                        onClick = onRetry,
                        leadingIcon = RuoIcons.Regenerate,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }

            if (!message.isStreaming && message.contentMd.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.offset(x = (-15).dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(0.dp),
                ) {
                    RuoRoundIconButton(
                        iconRes = RuoIcons.Copy,
                        contentDescription = stringResource(R.string.cd_copy_message),
                        onClick = { onCopyText(message.contentMd) },
                        visualSize = 36.dp,
                        iconSize = 18.dp,
                        elevated = false,
                        containerColor = Color.Transparent,
                        contentColor = colors.inkSoft,
                    )
                    if (canAct) {
                        RuoRoundIconButton(
                            iconRes = RuoIcons.Regenerate,
                            contentDescription = stringResource(R.string.cd_regenerate),
                            onClick = onRegenerate,
                            visualSize = 36.dp,
                            iconSize = 18.dp,
                            elevated = false,
                            containerColor = Color.Transparent,
                            contentColor = colors.inkSoft,
                        )
                    }
                    if (canAct && message.studyStep in 1..2) {
                        RuoSecondaryButton(
                            text = stringResource(R.string.show_full_solution),
                            onClick = onRequestFullSolution,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StudyStepBadge(step: Int) {
    val colors = RuoTheme.colors
    val clamped = step.coerceIn(1, 3)
    val label = if (clamped >= 3) {
        stringResource(R.string.study_step_full_label)
    } else {
        stringResource(R.string.study_step_label, clamped)
    }
    Row(
        modifier = Modifier
            .background(colors.surfaceMuted, RuoTheme.shapes.pill)
            .border(1.dp, colors.hairline, RuoTheme.shapes.pill)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            for (index in 1..3) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(if (index <= clamped) colors.ink else colors.hairline),
                )
            }
        }
        Text(
            text = label,
            style = RuoTheme.typography.chip,
            color = colors.ink,
        )
    }
}

@Composable
private fun OfflineBanner(modifier: Modifier = Modifier) {
    val colors = RuoTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surfaceMuted, RuoTheme.shapes.pill)
            .border(1.dp, colors.hairline, RuoTheme.shapes.pill)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RuoIcon(
            resId = RuoIcons.Offline,
            contentDescription = null,
            size = 16.dp,
            tint = colors.inkSoft,
        )
        Text(
            text = stringResource(R.string.offline_banner_text),
            style = RuoTheme.typography.caption,
            color = colors.inkSoft,
        )
    }
}

@Composable
private fun EditingBanner(
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = RuoTheme.colors
    Row(
        modifier = modifier
            .background(colors.surfaceMuted, RuoTheme.shapes.pill)
            .border(1.dp, colors.hairline, RuoTheme.shapes.pill)
            .padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        RuoIcon(
            resId = RuoIcons.Rename,
            contentDescription = null,
            size = 14.dp,
            tint = colors.inkSoft,
        )
        Text(
            text = stringResource(R.string.editing_message_banner),
            style = RuoTheme.typography.caption,
            color = colors.inkSoft,
        )
        RuoRoundIconButton(
            iconRes = RuoIcons.Close,
            contentDescription = stringResource(R.string.cd_cancel_edit),
            onClick = onCancel,
            visualSize = 28.dp,
            iconSize = 14.dp,
            elevated = false,
            containerColor = Color.Transparent,
            contentColor = colors.inkSoft,
        )
    }
}

@Composable
private fun FloatingComposer(
    text: String,
    pendingAttachments: List<PendingAttachmentUi>,
    viewModel: ChatViewModel,
    isStreaming: Boolean,
    isRecordingAudio: Boolean,
    isTranscribingAudio: Boolean,
    onTextChange: (String) -> Unit,
    onRemoveAttachment: (String) -> Unit,
    onCameraClick: () -> Unit,
    onPhotosClick: () -> Unit,
    onFilesClick: () -> Unit,
    onMicClick: () -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
) {
    val colors = RuoTheme.colors
    var showAttachMenu by remember { mutableStateOf(false) }
    val hasUploading = pendingAttachments.any { it.status == AttachmentUploadStatus.UPLOADING }
    val hasReadyAttachment = pendingAttachments.any { it.status == AttachmentUploadStatus.READY }
    val canSend = (text.isNotBlank() || hasReadyAttachment) &&
        !hasUploading &&
        !isStreaming &&
        !isRecordingAudio &&
        !isTranscribingAudio

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .ruoElevatedSurface(shape = RuoTheme.shapes.composer, background = colors.surface)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        if (pendingAttachments.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                pendingAttachments.forEach { item ->
                    val statusSuffix = when (item.status) {
                        AttachmentUploadStatus.UPLOADING -> " · " + stringResource(R.string.attachment_status_uploading)
                        AttachmentUploadStatus.FAILED -> " · " + stringResource(R.string.attachment_status_failed)
                        AttachmentUploadStatus.READY -> ""
                    }
                    if (item.mimeType.startsWith("image/") && item.cacheId != null) {
                        Column(
                            modifier = Modifier
                                .clip(RoundedCornerShape(18.dp))
                                .background(colors.surfaceMuted)
                                .border(1.dp, colors.hairline, RoundedCornerShape(18.dp))
                                .padding(6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box {
                                ChatAttachmentPreview(
                                    attachment = ChatAttachmentUi(
                                        name = item.filename,
                                        attachmentId = item.attachmentId.orEmpty(),
                                        cacheId = item.cacheId,
                                        mimeType = item.mimeType,
                                    ),
                                    viewModel = viewModel,
                                    onOpen = {},
                                    thumbnailSize = 68.dp,
                                )
                                RuoRoundIconButton(
                                    iconRes = RuoIcons.Close,
                                    contentDescription = stringResource(R.string.cd_remove_attachment),
                                    onClick = { onRemoveAttachment(item.localId) },
                                    visualSize = 24.dp,
                                    iconSize = 12.dp,
                                    containerColor = colors.surface,
                                    contentColor = colors.ink,
                                    modifier = Modifier.align(Alignment.TopEnd).offset(x = 4.dp, y = (-4).dp),
                                )
                            }
                            Text(
                                text = item.filename + statusSuffix,
                                style = RuoTheme.typography.caption,
                                color = colors.inkSoft,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 86.dp).padding(top = 4.dp),
                            )
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .clip(RuoTheme.shapes.pill)
                                .background(colors.surfaceMuted)
                                .border(1.dp, colors.hairline, RuoTheme.shapes.pill)
                                .padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = item.filename + statusSuffix,
                                style = RuoTheme.typography.chip,
                                color = colors.ink,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 180.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            RuoIcon(
                                resId = RuoIcons.Close,
                                contentDescription = stringResource(R.string.cd_remove_attachment),
                                tint = colors.inkSoft,
                                modifier = Modifier
                                    .size(16.dp)
                                    .clickable { onRemoveAttachment(item.localId) },
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 36.dp)
                .padding(horizontal = 6.dp, vertical = 4.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (text.isEmpty()) {
                val placeholderRes = when {
                    isRecordingAudio -> R.string.composer_listening
                    isTranscribingAudio -> R.string.composer_transcribing
                    else -> R.string.composer_placeholder
                }
                Text(
                    text = stringResource(placeholderRes),
                    style = RuoTheme.typography.bodyLarge,
                    color = colors.inkSoft,
                )
            }
            BasicTextField(
                value = text,
                onValueChange = onTextChange,
                enabled = !isRecordingAudio && !isTranscribingAudio,
                maxLines = 6,
                textStyle = RuoTheme.typography.bodyLarge.copy(color = colors.ink),
                cursorBrush = SolidColor(colors.ink),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box {
                RuoRoundIconButton(
                    iconRes = RuoIcons.NewChat,
                    contentDescription = stringResource(R.string.cd_attach),
                    onClick = { showAttachMenu = true },
                    enabled = !isStreaming && !isRecordingAudio,
                    visualSize = 38.dp,
                    iconSize = 20.dp,
                    elevated = false,
                    containerColor = colors.surfaceMuted,
                    contentColor = colors.ink,
                )
                DropdownMenu(
                    expanded = showAttachMenu,
                    onDismissRequest = { showAttachMenu = false },
                    containerColor = colors.surface,
                    shape = RoundedCornerShape(20.dp),
                ) {
                    AttachMenuOption(
                        iconRes = RuoIcons.Camera,
                        label = stringResource(R.string.attach_camera),
                        onClick = {
                            showAttachMenu = false
                            onCameraClick()
                        },
                    )
                    AttachMenuOption(
                        iconRes = RuoIcons.Photos,
                        label = stringResource(R.string.attach_photos),
                        onClick = {
                            showAttachMenu = false
                            onPhotosClick()
                        },
                    )
                    AttachMenuOption(
                        iconRes = RuoIcons.Files,
                        label = stringResource(R.string.attach_files),
                        onClick = {
                            showAttachMenu = false
                            onFilesClick()
                        },
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            RuoRoundIconButton(
                iconRes = if (isRecordingAudio) RuoIcons.Stop else RuoIcons.Mic,
                contentDescription = stringResource(
                    if (isRecordingAudio) R.string.cd_stop_recording else R.string.cd_mic,
                ),
                onClick = onMicClick,
                enabled = !isStreaming && !isTranscribingAudio,
                visualSize = 38.dp,
                iconSize = 20.dp,
                elevated = false,
                containerColor = if (isRecordingAudio) colors.ink else Color.Transparent,
                contentColor = if (isRecordingAudio) colors.onInk else colors.ink,
            )

            Spacer(modifier = Modifier.width(6.dp))

            val actionEnabled = isStreaming || canSend
            val buttonBg = if (actionEnabled) colors.ink else colors.surfaceMuted
            val buttonFg = if (actionEnabled) colors.onInk else colors.inkFaint
            RuoRoundIconButton(
                iconRes = if (isStreaming) RuoIcons.Stop else RuoIcons.ArrowUp,
                contentDescription = stringResource(
                    if (isStreaming) R.string.cd_stop_streaming else R.string.cd_send_message,
                ),
                onClick = { if (isStreaming) onStop() else onSend() },
                enabled = actionEnabled,
                visualSize = 38.dp,
                iconSize = 18.dp,
                elevated = false,
                containerColor = buttonBg,
                contentColor = buttonFg,
            )
        }
    }
}

@Composable
private fun AttachMenuOption(
    iconRes: Int,
    label: String,
    onClick: () -> Unit,
) {
    val colors = RuoTheme.colors
    DropdownMenuItem(
        text = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(end = 12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(colors.surfaceMuted),
                    contentAlignment = Alignment.Center,
                ) {
                    RuoIcon(
                        resId = iconRes,
                        contentDescription = null,
                        tint = colors.ink,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = label,
                    style = RuoTheme.typography.bodyLarge,
                    color = colors.ink,
                )
            }
        },
        onClick = onClick,
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RuoDrawerContent(
    conversations: List<ConversationSummary>,
    activeConversationId: String?,
    userEmail: String?,
    onOpenSearch: () -> Unit,
    onOpenSettings: () -> Unit,
    onSelectConversation: (String) -> Unit,
    onRenameConversation: (ConversationSummary) -> Unit,
    onDeleteConversation: (ConversationSummary) -> Unit,
    onNewChat: () -> Unit,
) {
    val colors = RuoTheme.colors
    var showAllChats by remember { mutableStateOf(false) }
    val visibleChats = if (showAllChats) conversations else conversations.take(DRAWER_DEFAULT_CHATS)

    ModalDrawerSheet(
        modifier = Modifier
            .fillMaxWidth(0.82f)
            .widthIn(max = 360.dp),
        drawerShape = RuoTheme.shapes.drawer,
        drawerContainerColor = colors.surface,
        drawerContentColor = colors.ink,
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.brand_title),
                    style = RuoTheme.typography.screenTitle,
                    color = colors.ink,
                )
                RuoRoundIconButton(
                    iconRes = RuoIcons.Search,
                    contentDescription = stringResource(R.string.cd_search),
                    onClick = onOpenSearch,
                    visualSize = 40.dp,
                    iconSize = 20.dp,
                    elevated = false,
                    containerColor = colors.surfaceMuted,
                )
            }

            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                thickness = 1.dp,
                color = colors.hairline,
            )

            Box(modifier = Modifier.weight(1f)) {
                if (visibleChats.isEmpty()) {
                    Text(
                        text = stringResource(R.string.drawer_no_conversations),
                        style = RuoTheme.typography.body,
                        color = colors.inkSoft,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        items(visibleChats, key = { it.id }) { conv ->
                            val isActive = conv.id == activeConversationId
                            var showConvMenu by remember { mutableStateOf(false) }
                            Box {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .clip(RuoTheme.shapes.pill)
                                        .background(if (isActive) colors.surfaceMuted else Color.Transparent)
                                        .combinedClickable(
                                            role = Role.Button,
                                            onClick = { onSelectConversation(conv.id) },
                                            onLongClick = { showConvMenu = true },
                                        )
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = conv.title,
                                        style = RuoTheme.typography.body,
                                        color = colors.ink,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                DropdownMenu(
                                    expanded = showConvMenu,
                                    onDismissRequest = { showConvMenu = false },
                                    containerColor = colors.surface,
                                ) {
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = stringResource(R.string.action_rename),
                                                style = RuoTheme.typography.body,
                                                color = colors.ink,
                                            )
                                        },
                                        leadingIcon = {
                                            RuoIcon(resId = RuoIcons.Rename, contentDescription = null, size = 18.dp)
                                        },
                                        onClick = {
                                            showConvMenu = false
                                            onRenameConversation(conv)
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = stringResource(R.string.action_delete),
                                                style = RuoTheme.typography.body,
                                                color = colors.error,
                                            )
                                        },
                                        leadingIcon = {
                                            RuoIcon(
                                                resId = RuoIcons.Delete,
                                                contentDescription = null,
                                                size = 18.dp,
                                                tint = colors.error,
                                            )
                                        },
                                        onClick = {
                                            showConvMenu = false
                                            onDeleteConversation(conv)
                                        },
                                    )
                                }
                            }

                        }
                        if (!showAllChats && conversations.size > DRAWER_DEFAULT_CHATS) {
                            item(key = "see_all") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 48.dp)
                                        .clip(RuoTheme.shapes.pill)
                                        .clickable(role = Role.Button) { showAllChats = true }
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = stringResource(R.string.see_all),
                                        style = RuoTheme.typography.body,
                                        color = colors.inkSoft,
                                    )
                                }
                            }

                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(24.dp)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, colors.surface),
                            ),
                        ),
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.surface)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                RuoPrimaryButton(
                    text = stringResource(R.string.new_chat),
                    onClick = onNewChat,
                    leadingIcon = RuoIcons.NewChat,
                )
                val initials = remember(userEmail) {
                    userEmail?.trim()?.takeIf { it.isNotEmpty() }?.take(1)?.uppercase() ?: "R"
                }
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(colors.surfaceMuted)
                        .border(1.5.dp, colors.surface, CircleShape)
                        .clickable(
                            role = Role.Button,
                            onClickLabel = stringResource(R.string.cd_settings),
                            onClick = onOpenSettings,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = initials,
                        style = RuoTheme.typography.rowTitle,
                        color = colors.ink,
                    )
                }
            }
        }
    }

}

private data class SaveDocumentRequest(
    val filename: String,
    val mimeType: String,
)

private class SaveDocumentContract : ActivityResultContract<SaveDocumentRequest, Uri?>() {
    override fun createIntent(context: Context, input: SaveDocumentRequest): Intent =
        Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = input.mimeType
            putExtra(Intent.EXTRA_TITLE, input.filename)
        }

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? =
        if (resultCode == Activity.RESULT_OK) intent?.data else null
}
