package io.luoijin.ruo.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.luoijin.ruo.R
import io.luoijin.ruo.core.ui.components.RuoCheckRow
import io.luoijin.ruo.core.ui.components.RuoConfirmDialog
import io.luoijin.ruo.core.ui.components.RuoGroupedDivider
import io.luoijin.ruo.core.ui.components.RuoGroupedList
import io.luoijin.ruo.core.ui.components.RuoIcons
import io.luoijin.ruo.core.ui.components.RuoListRow
import io.luoijin.ruo.core.ui.components.RuoRoundIconButton
import io.luoijin.ruo.core.ui.components.RuoSectionHeader
import io.luoijin.ruo.core.ui.theme.RuoTheme
import io.luoijin.ruo.data.ThemeMode

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    onOpenTheme: () -> Unit,
    onSignedOut: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            if (effect is SettingsEffect.SignedOut) {
                onSignedOut()
            }
        }
    }

    if (state.showSignOutDialog) {
        RuoConfirmDialog(
            title = stringResource(R.string.sign_out_dialog_title),
            message = stringResource(R.string.sign_out_dialog_message),
            confirmText = stringResource(R.string.sign_out_confirm),
            dismissText = stringResource(R.string.cancel),
            onConfirm = viewModel::confirmSignOut,
            onDismiss = { viewModel.setSignOutDialogVisible(false) },
            isDestructive = true,
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(RuoTheme.colors.canvas)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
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
            text = stringResource(R.string.settings_title),
            style = RuoTheme.typography.screenTitle,
            color = RuoTheme.colors.ink,
        )
        Spacer(modifier = Modifier.height(RuoTheme.spacing.sectionGap))

        RuoSectionHeader(title = stringResource(R.string.settings_section_appearance))
        Spacer(modifier = Modifier.height(6.dp))
        RuoGroupedList {
            val themeLabel = when (state.themeMode) {
                ThemeMode.AUTOMATIC -> stringResource(R.string.theme_automatic)
                ThemeMode.LIGHT -> stringResource(R.string.theme_light)
                ThemeMode.DARK -> stringResource(R.string.theme_dark)
            }
            RuoListRow(
                title = stringResource(R.string.settings_theme),
                value = themeLabel,
                leadingIcon = if (RuoTheme.colors.isDark) RuoIcons.Moon else RuoIcons.Sun,
                onClick = onOpenTheme,
            )
        }

        Spacer(modifier = Modifier.height(RuoTheme.spacing.sectionGap))
        RuoSectionHeader(title = stringResource(R.string.settings_section_account))
        Spacer(modifier = Modifier.height(6.dp))
        RuoGroupedList {
            RuoListRow(
                title = stringResource(R.string.settings_sign_out),
                subtitle = state.userEmail,
                leadingIcon = RuoIcons.Logout,
                showChevron = false,
                isDestructive = true,
                onClick = { viewModel.setSignOutDialogVisible(true) },
            )
        }
        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
fun ThemeSettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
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
            text = stringResource(R.string.theme_title),
            style = RuoTheme.typography.screenTitle,
            color = RuoTheme.colors.ink,
        )
        Spacer(modifier = Modifier.height(RuoTheme.spacing.sectionGap))

        RuoGroupedList {
            RuoCheckRow(
                title = stringResource(R.string.theme_automatic),
                selected = state.themeMode == ThemeMode.AUTOMATIC,
                onClick = { viewModel.selectTheme(ThemeMode.AUTOMATIC) },
            )
            RuoGroupedDivider()
            RuoCheckRow(
                title = stringResource(R.string.theme_light),
                selected = state.themeMode == ThemeMode.LIGHT,
                leadingIcon = RuoIcons.Sun,
                onClick = { viewModel.selectTheme(ThemeMode.LIGHT) },
            )
            RuoGroupedDivider()
            RuoCheckRow(
                title = stringResource(R.string.theme_dark),
                selected = state.themeMode == ThemeMode.DARK,
                leadingIcon = RuoIcons.Moon,
                onClick = { viewModel.selectTheme(ThemeMode.DARK) },
            )
        }
    }
}
