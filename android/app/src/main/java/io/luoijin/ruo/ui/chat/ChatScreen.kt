package io.luoijin.ruo.ui.chat

import android.content.ClipData
import android.content.ClipboardManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.luoijin.ruo.R
import io.luoijin.ruo.core.rustbridge.ConversationSummary
import io.luoijin.ruo.core.rustbridge.LocalMessageStatus
import io.luoijin.ruo.core.rustbridge.MessageRole
import io.luoijin.ruo.core.ui.components.RuoBottomSheet
import io.luoijin.ruo.core.ui.components.RuoCheckRow
import io.luoijin.ruo.core.ui.components.RuoChip
import io.luoijin.ruo.core.ui.components.RuoEmptyState
import io.luoijin.ruo.core.ui.components.RuoGroupedDivider
import io.luoijin.ruo.core.ui.components.RuoGroupedList
import io.luoijin.ruo.core.ui.components.RuoIcon
import io.luoijin.ruo.core.ui.components.RuoIcons
import io.luoijin.ruo.core.ui.components.RuoMarkdownText
import io.luoijin.ruo.core.ui.components.RuoPrimaryButton
import io.luoijin.ruo.core.ui.components.RuoRoundIconButton
import io.luoijin.ruo.core.ui.components.RuoSearchField
import io.luoijin.ruo.core.ui.components.RuoSecondaryButton
import io.luoijin.ruo.core.ui.components.RuoSectionHeader
import io.luoijin.ruo.core.ui.components.RuoSnackbar
import io.luoijin.ruo.core.ui.components.RuoTypingDots
import io.luoijin.ruo.core.ui.theme.RuoTheme
import io.luoijin.ruo.core.ui.theme.ruoElevatedSurface
import io.luoijin.ruo.data.AiLanguageOption
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun ChatScreen(
    viewModel: ChatViewModel,
    initialConversationId: String?,
    onOpenHistory: () -> Unit,
    onOpenSettings: () -> Unit,
    onSignedOut: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val context = LocalContext.current
    val clipboard = remember(context) { context.getSystemService(ClipboardManager::class.java) }
    var snackbarRes by remember { mutableStateOf<Int?>(null) }
    var showDrawerSearch by remember { mutableStateOf(false) }
    var showLanguageSheet by remember { mutableStateOf(false) }
    val solvePromptText = stringResource(R.string.show_full_solution_prompt)

    LaunchedEffect(initialConversationId) {
        if (initialConversationId != null) {
            viewModel.onIntent(ChatIntent.OpenConversation(initialConversationId))
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                ChatEffect.ScrollToBottom -> {
                    if (state.messages.isNotEmpty()) {
                        listState.animateScrollToItem(state.messages.lastIndex)
                    }
                }
                ChatEffect.SignedOut -> onSignedOut()
                is ChatEffect.ShowMessage -> snackbarRes = effect.messageRes
            }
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

    ModalNavigationDrawer(
        drawerState = drawerState,
        scrimColor = RuoTheme.colors.scrim,
        drawerContent = {
            RuoDrawerContent(
                conversations = state.conversations,
                activeConversationId = state.conversationId,
                searchQuery = state.drawerSearchQuery,
                showSearch = showDrawerSearch,
                userEmail = state.userEmail,
                onToggleSearch = { showDrawerSearch = !showDrawerSearch },
                onSearchChanged = { viewModel.onIntent(ChatIntent.DrawerSearchChanged(it)) },
                onOpenHistory = {
                    scope.launch { drawerState.close() }
                    onOpenHistory()
                },
                onOpenSettings = {
                    scope.launch { drawerState.close() }
                    onOpenSettings()
                },
                onSelectConversation = { id ->
                    scope.launch { drawerState.close() }
                    viewModel.onIntent(ChatIntent.OpenConversation(id))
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
            Column(modifier = Modifier.fillMaxSize()) {
                ChatTopBar(
                    title = state.conversationTitle,
                    studyModeEnabled = state.studyModeEnabled,
                    onOpenDrawer = { scope.launch { drawerState.open() } },
                    onToggleStudyMode = { viewModel.onIntent(ChatIntent.ToggleStudyMode) },
                    onNewChat = { viewModel.onIntent(ChatIntent.NewChat) },
                )

                val displayLangOption = remember(state.activeLanguageCode, state.detectedLanguageCode) {
                    val effectiveCode = if (state.activeLanguageCode == AiLanguageOption.AUTO.code &&
                        state.detectedLanguageCode != null
                    ) {
                        state.detectedLanguageCode
                    } else {
                        state.activeLanguageCode
                    }
                    AiLanguageOption.fromCode(effectiveCode)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    RuoChip(
                        label = stringResource(displayLangOption.labelRes),
                        selected = false,
                        leadingIcon = RuoIcons.Language,
                        onClick = { showLanguageSheet = true },
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    if (state.messages.isEmpty()) {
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
                                bottom = 104.dp,
                            ),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            items(
                                items = state.messages,
                                key = { it.stableKey },
                            ) { msg ->
                                ChatMessageRow(
                                    message = msg,
                                    canRequestFullSolution = !state.isStreaming,
                                    onCopyText = { text ->
                                        clipboard?.setPrimaryClip(ClipData.newPlainText("ruo", text))
                                        snackbarRes = R.string.copied_to_clipboard
                                    },
                                    onRetry = { viewModel.onIntent(ChatIntent.RetryMessage(msg.clientMsgId)) },
                                    onRequestFullSolution = {
                                        viewModel.onIntent(ChatIntent.RequestFullSolution(solvePromptText))
                                    },
                                )
                            }
                        }
                    }

                    androidx.compose.animation.AnimatedVisibility(
                        visible = showScrollToBottom,
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 16.dp, bottom = 88.dp),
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

                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .imePadding()
                            .navigationBarsPadding(),
                    ) {
                        // Subtle canvas fade behind the floating composer without blocking touches.
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            Color.Transparent,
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
                            FloatingComposer(
                                text = state.composerText,
                                isStreaming = state.isStreaming,
                                onTextChange = { viewModel.onIntent(ChatIntent.ComposerTextChanged(it)) },
                                onSend = { viewModel.onIntent(ChatIntent.SendMessage) },
                                onStop = { viewModel.onIntent(ChatIntent.StopStreaming) },
                            )
                        }
                    }
                }
            }
            if (showLanguageSheet) {
                val selectedOption = AiLanguageOption.fromCode(state.activeLanguageCode)
                RuoBottomSheet(onDismissRequest = { showLanguageSheet = false }) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = RuoTheme.spacing.screenPadding)
                            .padding(bottom = 24.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.language_sheet_title),
                            style = RuoTheme.typography.sectionTitle,
                            color = RuoTheme.colors.ink,
                            modifier = Modifier.padding(bottom = 12.dp),
                        )
                        RuoGroupedList {
                            AiLanguageOption.entries.forEachIndexed { index, option ->
                                if (index > 0) {
                                    RuoGroupedDivider()
                                }
                                RuoCheckRow(
                                    title = stringResource(option.labelRes),
                                    selected = selectedOption == option,
                                    onClick = {
                                        viewModel.onIntent(ChatIntent.SelectConversationLanguage(option.code))
                                        showLanguageSheet = false
                                    },
                                )
                            }
                        }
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
    onNewChat: () -> Unit,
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
        Spacer(modifier = Modifier.width(8.dp))
        RuoRoundIconButton(
            iconRes = RuoIcons.NewChat,
            contentDescription = stringResource(R.string.cd_new_chat),
            onClick = onNewChat,
        )
    }
}

@Composable
private fun ChatMessageRow(
    message: ChatMessageUi,
    canRequestFullSolution: Boolean,
    onCopyText: (String) -> Unit,
    onRetry: () -> Unit,
    onRequestFullSolution: () -> Unit,
) {
    val colors = RuoTheme.colors
    if (message.role == MessageRole.USER) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
        ) {
            Box(
                modifier = Modifier
                    .widthIn(max = 300.dp)
                    .background(colors.ink, RuoTheme.shapes.userBubble)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Text(
                    text = message.contentMd,
                    style = RuoTheme.typography.bodyLarge,
                    color = colors.onInk,
                )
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
                    )
                }
            }

            if (!message.isStreaming && message.contentMd.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                    if (canRequestFullSolution && message.studyStep in 1..2) {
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
private fun FloatingComposer(
    text: String,
    isStreaming: Boolean,
    onTextChange: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
) {
    val colors = RuoTheme.colors
    val canSend = text.isNotBlank() && !isStreaming

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .ruoElevatedSurface(shape = RuoTheme.shapes.composer, background = colors.surface)
            .padding(start = 18.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .defaultMinSize(minHeight = 44.dp)
                .padding(vertical = 8.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (text.isEmpty()) {
                Text(
                    text = stringResource(R.string.composer_placeholder),
                    style = RuoTheme.typography.bodyLarge,
                    color = colors.inkSoft,
                )
            }
            BasicTextField(
                value = text,
                onValueChange = onTextChange,
                maxLines = 6,
                textStyle = RuoTheme.typography.bodyLarge.copy(color = colors.ink),
                cursorBrush = SolidColor(colors.ink),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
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
            visualSize = 44.dp,
            iconSize = 20.dp,
            elevated = false,
            containerColor = buttonBg,
            contentColor = buttonFg,
        )
    }
}

@Composable
private fun RuoDrawerContent(
    conversations: List<ConversationSummary>,
    activeConversationId: String?,
    searchQuery: String,
    showSearch: Boolean,
    userEmail: String?,
    onToggleSearch: () -> Unit,
    onSearchChanged: (String) -> Unit,
    onOpenHistory: () -> Unit,
    onOpenSettings: () -> Unit,
    onSelectConversation: (String) -> Unit,
    onNewChat: () -> Unit,
) {
    val colors = RuoTheme.colors
    val filtered = remember(conversations, searchQuery) {
        if (searchQuery.isBlank()) {
            conversations
        } else {
            conversations.filter { it.title.contains(searchQuery, ignoreCase = true) }
        }
    }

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
                    onClick = onToggleSearch,
                    visualSize = 40.dp,
                    iconSize = 20.dp,
                    elevated = false,
                    containerColor = colors.surfaceMuted,
                )
            }

            if (showSearch) {
                RuoSearchField(
                    value = searchQuery,
                    onValueChange = onSearchChanged,
                    placeholder = stringResource(R.string.search_conversations_placeholder),
                    clearContentDescription = stringResource(R.string.cd_clear_search),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                )
            }

            DrawerDestinationRow(
                title = stringResource(R.string.nav_history),
                iconRes = RuoIcons.History,
                onClick = onOpenHistory,
            )
            DrawerDestinationRow(
                title = stringResource(R.string.nav_settings),
                iconRes = RuoIcons.Settings,
                onClick = onOpenSettings,
            )

            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                thickness = 1.dp,
                color = colors.hairline,
            )

            RuoSectionHeader(
                title = stringResource(R.string.drawer_recent_label),
                modifier = Modifier.padding(horizontal = 16.dp),
            )

            Box(modifier = Modifier.weight(1f)) {
                if (filtered.isEmpty()) {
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
                        items(filtered, key = { it.id }) { conv ->
                            val isActive = conv.id == activeConversationId
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(RuoTheme.shapes.pill)
                                    .background(if (isActive) colors.surfaceMuted else Color.Transparent)
                                    .clickable(role = Role.Button) { onSelectConversation(conv.id) }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = conv.title,
                                    style = RuoTheme.typography.body,
                                    color = colors.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        item(key = "see_all") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(RuoTheme.shapes.pill)
                                    .clickable(role = Role.Button, onClick = onOpenHistory)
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

@Composable
private fun DrawerDestinationRow(
    title: String,
    iconRes: Int,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 52.dp)
            .padding(horizontal = 12.dp)
            .clip(RuoTheme.shapes.pill)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RuoIcon(
            resId = iconRes,
            contentDescription = null,
            size = 22.dp,
            tint = RuoTheme.colors.ink,
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = title,
            style = RuoTheme.typography.rowTitle,
            color = RuoTheme.colors.ink,
        )
    }
}
