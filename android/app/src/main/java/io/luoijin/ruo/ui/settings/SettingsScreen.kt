package io.luoijin.ruo.ui.settings

import androidx.annotation.RawRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.luoijin.ruo.R
import io.luoijin.ruo.core.ui.components.RuoCard
import io.luoijin.ruo.core.ui.components.RuoCheckRow
import io.luoijin.ruo.core.ui.components.RuoConfirmDialog
import io.luoijin.ruo.core.ui.components.RuoGroupedDivider
import io.luoijin.ruo.core.ui.components.RuoGroupedList
import io.luoijin.ruo.core.ui.components.RuoIcon
import io.luoijin.ruo.core.ui.components.RuoIcons
import io.luoijin.ruo.core.ui.components.RuoListRow
import io.luoijin.ruo.core.ui.components.RuoMarkdownText
import io.luoijin.ruo.core.ui.components.RuoRoundIconButton
import io.luoijin.ruo.core.ui.components.RuoSectionHeader
import io.luoijin.ruo.core.ui.components.RuoToggle
import io.luoijin.ruo.core.ui.theme.RuoTheme
import io.luoijin.ruo.data.ThemeMode
import io.luoijin.ruo.data.UiLanguageOption

@Composable
private fun SettingsTopBar(
    title: String,
    onBack: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RuoRoundIconButton(
            iconRes = RuoIcons.Back,
            contentDescription = stringResource(R.string.cd_back),
            onClick = onBack,
            visualSize = 40.dp,
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = title,
            style = RuoTheme.typography.screenTitle,
            color = RuoTheme.colors.ink,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    onOpenTheme: () -> Unit,
    onOpenAppLanguage: () -> Unit,
    onOpenAbout: () -> Unit,
    onSignedOut: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            if (effect is SettingsEffect.SignedOut) {
                onSignedOut()
            } else if (effect is SettingsEffect.AccountDeleted) {
                onSignedOut()
            }
        }
    }

    if (state.showSignOutDialog) {
        RuoConfirmDialog(
            title = stringResource(R.string.settings_signout_title),
            message = stringResource(R.string.settings_signout_body),
            confirmText = stringResource(R.string.sign_out_confirm),
            dismissText = stringResource(R.string.cancel),
            onConfirm = viewModel::confirmSignOut,
            onDismiss = { viewModel.setSignOutDialogVisible(false) },
            isDestructive = true,
        )
    }
    if (state.showDeleteAccountDialog) {
        RuoConfirmDialog(
            title = stringResource(R.string.settings_delete_account_title),
            message = stringResource(R.string.settings_delete_account_body),
            confirmText = stringResource(R.string.settings_delete_account_confirm),
            dismissText = stringResource(R.string.cancel),
            onConfirm = viewModel::confirmDeleteAccount,
            onDismiss = { viewModel.setDeleteAccountDialogVisible(false) },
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
        SettingsTopBar(
            title = stringResource(R.string.settings_title),
            onBack = onBack,
        )
        Spacer(modifier = Modifier.height(RuoTheme.spacing.sectionGap))

        RuoSectionHeader(title = stringResource(R.string.settings_section_appearance))
        Spacer(modifier = Modifier.height(6.dp))
        RuoGroupedList {
            val themeLabel = when (state.themeMode) {
                ThemeMode.AUTOMATIC -> stringResource(R.string.theme_system)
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
        RuoSectionHeader(title = stringResource(R.string.settings_section_study_language))
        Spacer(modifier = Modifier.height(6.dp))
        RuoGroupedList {
            StudyModeDefaultRow(
                checked = state.studyModeDefault,
                onCheckedChange = viewModel::setStudyModeDefault,
            )
            RuoGroupedDivider()
            RuoListRow(
                title = stringResource(R.string.settings_app_language),
                value = stringResource(state.uiLang.labelRes),
                leadingIcon = RuoIcons.Language,
                onClick = onOpenAppLanguage,
            )
        }

        Spacer(modifier = Modifier.height(RuoTheme.spacing.sectionGap))
        RuoSectionHeader(title = stringResource(R.string.settings_section_about))
        Spacer(modifier = Modifier.height(6.dp))
        RuoGroupedList {
            RuoListRow(
                title = stringResource(R.string.settings_about),
                onClick = onOpenAbout,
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
            RuoGroupedDivider()
            RuoListRow(
                title = stringResource(R.string.settings_delete_account),
                leadingIcon = RuoIcons.Delete,
                showChevron = false,
                isDestructive = true,
                onClick = { viewModel.setDeleteAccountDialogVisible(true) },
            )
        }
        if (state.isDeletingAccount) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.settings_delete_account_progress),
                style = RuoTheme.typography.caption,
                color = RuoTheme.colors.inkSoft,
            )
        }
        state.accountErrorRes?.let { messageRes ->
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(messageRes),
                style = RuoTheme.typography.body,
                color = RuoTheme.colors.error,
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
        SettingsTopBar(
            title = stringResource(R.string.theme_title),
            onBack = onBack,
        )
        Spacer(modifier = Modifier.height(RuoTheme.spacing.sectionGap))

        RuoGroupedList {
            RuoCheckRow(
                title = stringResource(R.string.theme_system),
                selected = state.themeMode == ThemeMode.AUTOMATIC,
                onClick = { viewModel.selectTheme(ThemeMode.AUTOMATIC) },
            )
            RuoGroupedDivider()
            RuoCheckRow(
                title = stringResource(R.string.theme_light),
                selected = state.themeMode == ThemeMode.LIGHT,
                onClick = { viewModel.selectTheme(ThemeMode.LIGHT) },
            )
            RuoGroupedDivider()
            RuoCheckRow(
                title = stringResource(R.string.theme_dark),
                selected = state.themeMode == ThemeMode.DARK,
                onClick = { viewModel.selectTheme(ThemeMode.DARK) },
            )
        }
    }
}

@Composable
private fun StudyModeDefaultRow(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = RuoTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Switch,
            ) { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RuoIcon(
            resId = RuoIcons.Study,
            contentDescription = null,
            size = 20.dp,
            tint = colors.ink,
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.settings_study_mode_default),
                style = RuoTheme.typography.rowTitle,
                color = colors.ink,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = stringResource(R.string.settings_study_mode_subtitle),
                style = RuoTheme.typography.body,
                color = colors.inkSoft,
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        RuoToggle(
            checked = checked,
            onCheckedChange = onCheckedChange,
            contentDescription = stringResource(R.string.settings_study_mode_default),
        )
    }
}

@Composable
fun UiLanguageSettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val options = UiLanguageOption.entries

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(RuoTheme.colors.canvas)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = RuoTheme.spacing.screenPadding),
    ) {
        Spacer(modifier = Modifier.height(10.dp))
        SettingsTopBar(
            title = stringResource(R.string.app_language_title),
            onBack = onBack,
        )
        Spacer(modifier = Modifier.height(RuoTheme.spacing.sectionGap))

        RuoGroupedList {
            options.forEachIndexed { index, option ->
                if (index > 0) {
                    RuoGroupedDivider()
                }
                RuoCheckRow(
                    title = stringResource(option.labelRes),
                    selected = state.uiLang == option,
                    onClick = { viewModel.selectUiLang(option) },
                )
            }
        }
    }
}

@Composable
fun AboutSettingsScreen(
    onBack: () -> Unit,
    onOpenPrivacyPolicy: () -> Unit,
    onOpenTerms: () -> Unit,
    onOpenLicenses: () -> Unit,
) {
    val context = LocalContext.current
    val versionName = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0)?.versionName
    }.getOrNull().orEmpty().ifBlank { "1.0" }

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
        SettingsTopBar(
            title = stringResource(R.string.about_title),
            onBack = onBack,
        )
        Spacer(modifier = Modifier.height(RuoTheme.spacing.sectionGap))

        RuoGroupedList {
            RuoListRow(
                title = stringResource(R.string.settings_terms),
                onClick = onOpenTerms,
            )
            RuoGroupedDivider()
            RuoListRow(
                title = stringResource(R.string.settings_privacy_policy),
                onClick = onOpenPrivacyPolicy,
            )
            RuoGroupedDivider()
            RuoListRow(
                title = stringResource(R.string.settings_about_licenses),
                onClick = onOpenLicenses,
            )
            RuoGroupedDivider()
            RuoListRow(
                title = stringResource(R.string.about_app_name),
                subtitle = versionName,
                showChevron = false,
                onClick = {},
            )
        }
        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
fun PrivacyPolicyScreen(onBack: () -> Unit) {
    LegalDocumentScreen(
        title = stringResource(R.string.privacy_title),
        documentRes = R.raw.privacy_policy_draft,
        onBack = onBack,
    )
}

@Composable
fun TermsOfUseScreen(onBack: () -> Unit) {
    LegalDocumentScreen(
        title = stringResource(R.string.terms_title),
        documentRes = R.raw.terms_of_use_draft,
        onBack = onBack,
    )
}

@Composable
fun OpenSourceLicensesScreen(onBack: () -> Unit) {
    val licenses = stringResource(R.string.about_licenses_body)
        .lineSequence()
        .filter(String::isNotBlank)
        .toList()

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
        SettingsTopBar(
            title = stringResource(R.string.about_licenses_title),
            onBack = onBack,
        )
        Spacer(modifier = Modifier.height(RuoTheme.spacing.sectionGap))
        RuoGroupedList {
            licenses.forEachIndexed { index, entry ->
                if (index > 0) {
                    RuoGroupedDivider()
                }
                val licenseStart = entry.lastIndexOf(" (")
                RuoListRow(
                    title = if (licenseStart >= 0) entry.substring(0, licenseStart) else entry,
                    subtitle = if (licenseStart >= 0) {
                        entry.substring(licenseStart + 2).removeSuffix(")")
                    } else {
                        null
                    },
                    showChevron = false,
                    onClick = {},
                )
            }
        }
        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
private fun LegalDocumentScreen(
    title: String,
    @RawRes documentRes: Int,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val markdown = remember(context, documentRes) {
        context.resources.openRawResource(documentRes).bufferedReader().use { it.readText() }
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
        SettingsTopBar(title = title, onBack = onBack)
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.legal_draft_label),
            style = RuoTheme.typography.caption,
            color = RuoTheme.colors.inkSoft,
        )
        Spacer(modifier = Modifier.height(RuoTheme.spacing.sectionGap))
        RuoMarkdownText(
            markdown = markdown,
            copyCodeContentDescription = stringResource(R.string.cd_copy_code),
            onCopyCode = {},
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(24.dp))
    }
}
