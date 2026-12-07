package io.luoijin.ruo.ui.history

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.luoijin.ruo.R
import io.luoijin.ruo.core.rustbridge.ConversationSummary
import io.luoijin.ruo.core.ui.components.RuoConfirmDialog
import io.luoijin.ruo.core.ui.components.RuoGroupedList
import io.luoijin.ruo.core.ui.components.RuoIcon
import io.luoijin.ruo.core.ui.components.RuoIcons
import io.luoijin.ruo.core.ui.components.RuoPrimaryButton
import io.luoijin.ruo.core.ui.components.RuoRoundIconButton
import io.luoijin.ruo.core.ui.components.RuoSearchField
import io.luoijin.ruo.core.ui.components.RuoSecondaryButton
import io.luoijin.ruo.core.ui.components.RuoTextField
import io.luoijin.ruo.core.ui.theme.RuoTheme

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HistoryScreen(
    viewModel: HistoryViewModel,
    onBack: () -> Unit,
    onOpenConversation: (String) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var menuTarget by remember { mutableStateOf<ConversationSummary?>(null) }
    var renameTarget by remember { mutableStateOf<ConversationSummary?>(null) }
    var renameDraft by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<ConversationSummary?>(null) }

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
                        viewModel.renameConversation(target.id, renameDraft)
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
                viewModel.deleteConversation(target.id)
                deleteTarget = null
            },
            onDismiss = { deleteTarget = null },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(RuoTheme.colors.canvas)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = RuoTheme.spacing.screenPadding),
    ) {
        Spacer(modifier = Modifier.height(10.dp))
        RuoRoundIconButton(
            iconRes = RuoIcons.Back,
            contentDescription = stringResource(R.string.cd_back),
            onClick = onBack,
        )
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = stringResource(R.string.history_title),
            style = RuoTheme.typography.screenTitle,
            color = RuoTheme.colors.ink,
        )
        Spacer(modifier = Modifier.height(16.dp))
        RuoSearchField(
            value = state.query,
            onValueChange = viewModel::onQueryChanged,
            placeholder = stringResource(R.string.search_conversations_placeholder),
            clearContentDescription = stringResource(R.string.cd_clear_search),
        )
        Spacer(modifier = Modifier.height(16.dp))

        if (state.conversations.isEmpty()) {
            Text(
                text = stringResource(R.string.history_empty),
                style = RuoTheme.typography.body,
                color = RuoTheme.colors.inkSoft,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 12.dp),
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(state.conversations, key = { it.id }) { conv ->
                    Box(modifier = Modifier.fillMaxWidth()) {
                        RuoGroupedList(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 56.dp)
                                    .combinedClickable(
                                        role = Role.Button,
                                        onClick = { onOpenConversation(conv.id) },
                                        onLongClick = { menuTarget = conv },
                                    )
                                    .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = conv.title,
                                    style = RuoTheme.typography.rowTitle,
                                    color = RuoTheme.colors.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                RuoRoundIconButton(
                                    iconRes = RuoIcons.More,
                                    contentDescription = stringResource(R.string.cd_conversation_actions),
                                    onClick = { menuTarget = conv },
                                    visualSize = 36.dp,
                                    iconSize = 18.dp,
                                    elevated = false,
                                    containerColor = androidx.compose.ui.graphics.Color.Transparent,
                                    contentColor = RuoTheme.colors.inkSoft,
                                )
                            }
                        }

                        DropdownMenu(
                            expanded = menuTarget?.id == conv.id,
                            onDismissRequest = { menuTarget = null },
                            containerColor = RuoTheme.colors.surface,
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = stringResource(R.string.action_rename),
                                        style = RuoTheme.typography.body,
                                        color = RuoTheme.colors.ink,
                                    )
                                },
                                leadingIcon = {
                                    RuoIcon(resId = RuoIcons.Rename, contentDescription = null, size = 18.dp)
                                },
                                onClick = {
                                    menuTarget = null
                                    renameDraft = conv.title
                                    renameTarget = conv
                                },
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = stringResource(R.string.action_delete),
                                        style = RuoTheme.typography.body,
                                        color = RuoTheme.colors.error,
                                    )
                                },
                                leadingIcon = {
                                    RuoIcon(
                                        resId = RuoIcons.Delete,
                                        contentDescription = null,
                                        size = 18.dp,
                                        tint = RuoTheme.colors.error,
                                    )
                                },
                                onClick = {
                                    menuTarget = null
                                    deleteTarget = conv
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
