package io.luoijin.ruo.ui.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.luoijin.ruo.R
import io.luoijin.ruo.core.ui.components.RuoCard
import io.luoijin.ruo.core.ui.components.RuoIcon
import io.luoijin.ruo.core.ui.components.RuoIcons
import io.luoijin.ruo.core.ui.components.RuoPrimaryButton
import io.luoijin.ruo.core.ui.components.RuoRoundIconButton
import io.luoijin.ruo.core.ui.components.RuoSecondaryButton
import io.luoijin.ruo.core.ui.components.RuoTextField
import io.luoijin.ruo.core.ui.theme.RuoTheme

@Composable
fun SignInScreen(
    viewModel: AuthViewModel,
    onNavigateToVerify: (String) -> Unit,
    onSignedIn: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            when (effect) {
                is AuthEffect.NavigateToVerify -> onNavigateToVerify(effect.email)
                AuthEffect.NavigateToChat -> onSignedIn()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(RuoTheme.colors.canvas)
            .statusBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = RuoTheme.spacing.screenPadding, vertical = 24.dp),
    ) {
        RuoIcon(
            resId = RuoIcons.BrandMark,
            contentDescription = null,
            size = 32.dp,
            tint = RuoTheme.colors.ink,
        )
        Spacer(modifier = Modifier.height(20.dp))
        Text(
            text = stringResource(R.string.sign_in_title),
            style = RuoTheme.typography.screenTitle,
            color = RuoTheme.colors.ink,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.sign_in_subtitle),
            style = RuoTheme.typography.body,
            color = RuoTheme.colors.inkSoft,
        )
        Spacer(modifier = Modifier.height(RuoTheme.spacing.sectionGap))

        RuoCard(modifier = Modifier.fillMaxWidth()) {
            RuoTextField(
                value = state.email,
                onValueChange = { viewModel.onIntent(AuthIntent.EmailChanged(it)) },
                placeholder = stringResource(R.string.email_placeholder),
                errorText = state.emailErrorRes?.let { stringResource(it) },
                enabled = !state.isLoading,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Email,
                    imeAction = if (state.showInviteField) ImeAction.Next else ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(
                    onDone = { viewModel.onIntent(AuthIntent.RequestCode) },
                ),
            )

            if (state.showInviteField) {
                Spacer(modifier = Modifier.height(RuoTheme.spacing.gap))
                RuoTextField(
                    value = state.inviteCode,
                    onValueChange = { viewModel.onIntent(AuthIntent.InviteCodeChanged(it)) },
                    placeholder = stringResource(R.string.invite_code_placeholder),
                    enabled = !state.isLoading,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = { viewModel.onIntent(AuthIntent.RequestCode) },
                    ),
                )
            } else {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.invite_code_placeholder),
                    style = RuoTheme.typography.caption,
                    color = RuoTheme.colors.inkSoft,
                    modifier = Modifier
                        .clickable { viewModel.onIntent(AuthIntent.ToggleInviteField) }
                        .padding(vertical = 4.dp),
                )
            }

            if (state.bannerErrorRes != null) {
                Spacer(modifier = Modifier.height(RuoTheme.spacing.gap))
                Text(
                    text = stringResource(requireNotNull(state.bannerErrorRes)),
                    style = RuoTheme.typography.body,
                    color = RuoTheme.colors.error,
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
            RuoPrimaryButton(
                text = stringResource(R.string.send_code),
                onClick = { viewModel.onIntent(AuthIntent.RequestCode) },
                loading = state.isLoading,
                enabled = state.email.isNotBlank(),
                leadingIcon = RuoIcons.Email,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
fun VerifyCodeScreen(
    email: String,
    viewModel: AuthViewModel,
    onBack: () -> Unit,
    onSignedIn: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(email) {
        if (state.email != email) {
            viewModel.setPendingEmail(email)
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.effects.collect { effect ->
            if (effect is AuthEffect.NavigateToChat) {
                onSignedIn()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(RuoTheme.colors.canvas)
            .statusBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = RuoTheme.spacing.screenPadding, vertical = 16.dp),
    ) {
        RuoRoundIconButton(
            iconRes = RuoIcons.Back,
            contentDescription = stringResource(R.string.cd_back),
            onClick = onBack,
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.verify_title),
            style = RuoTheme.typography.screenTitle,
            color = RuoTheme.colors.ink,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.verify_subtitle, email),
            style = RuoTheme.typography.body,
            color = RuoTheme.colors.inkSoft,
        )
        Spacer(modifier = Modifier.height(RuoTheme.spacing.sectionGap))

        RuoCard(modifier = Modifier.fillMaxWidth()) {
            RuoTextField(
                value = state.code,
                onValueChange = { viewModel.onIntent(AuthIntent.CodeChanged(it)) },
                placeholder = stringResource(R.string.code_placeholder),
                errorText = state.codeErrorRes?.let { stringResource(it) },
                enabled = !state.isLoading,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(
                    onDone = { viewModel.onIntent(AuthIntent.VerifyCode) },
                ),
            )
            Spacer(modifier = Modifier.height(16.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                RuoPrimaryButton(
                    text = stringResource(R.string.verify_button),
                    onClick = { viewModel.onIntent(AuthIntent.VerifyCode) },
                    loading = state.isLoading,
                    enabled = state.code.length == 6,
                    modifier = Modifier.fillMaxWidth(),
                )
                RuoSecondaryButton(
                    text = stringResource(R.string.resend_code),
                    onClick = { viewModel.onIntent(AuthIntent.ResendCode) },
                    enabled = !state.isLoading,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
