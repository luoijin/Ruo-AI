package io.luoijin.ruo.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.luoijin.ruo.R
import io.luoijin.ruo.core.ui.components.RuoGroupedList
import io.luoijin.ruo.core.ui.components.RuoIcons
import io.luoijin.ruo.core.ui.components.RuoListRow
import io.luoijin.ruo.core.ui.components.RuoRoundIconButton
import io.luoijin.ruo.core.ui.components.RuoSearchField
import io.luoijin.ruo.core.ui.theme.RuoTheme

@Composable
fun HistoryScreen(
    viewModel: HistoryViewModel,
    onBack: () -> Unit,
    onOpenConversation: (String) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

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
                    RuoGroupedList(modifier = Modifier.fillMaxWidth()) {
                        RuoListRow(
                            title = conv.title,
                            onClick = { onOpenConversation(conv.id) },
                        )
                    }
                }
            }
        }
    }
}
