package io.luoijin.ruo.core.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.luoijin.ruo.core.ui.theme.RuoTheme
import io.luoijin.ruo.core.ui.theme.ruoElevatedSurface

@Composable
fun RuoIcon(
    @DrawableRes resId: Int,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    tint: Color = LocalContentColor.current,
) {
    Icon(
        painter = painterResource(id = resId),
        contentDescription = contentDescription,
        modifier = modifier.size(size),
        tint = tint,
    )
}

@Composable
fun RuoRoundIconButton(
    @DrawableRes iconRes: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    visualSize: Dp = 44.dp,
    iconSize: Dp = 24.dp,
    elevated: Boolean = true,
    containerColor: Color = RuoTheme.colors.surface,
    contentColor: Color = RuoTheme.colors.ink,
) {
    val colors = RuoTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.98f else 1f,
        animationSpec = tween(RuoTheme.motion.duration(RuoTheme.motion.pressMs)),
        label = "roundIconScale",
    )

    val resolvedContainer = if (enabled) containerColor else colors.surfaceMuted
    val resolvedTint = if (enabled) contentColor else colors.inkFaint
    val surfaceModifier = if (elevated) {
        Modifier
            .size(visualSize)
            .ruoElevatedSurface(shape = CircleShape, background = resolvedContainer)
    } else {
        Modifier
            .size(visualSize)
            .background(color = resolvedContainer, shape = CircleShape)
    }

    Box(
        modifier = modifier
            .defaultMinSize(
                minWidth = RuoTheme.spacing.minTouchTarget,
                minHeight = RuoTheme.spacing.minTouchTarget,
            )
            .scale(scale)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClickLabel = contentDescription,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = surfaceModifier.clip(CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            RuoIcon(
                resId = iconRes,
                contentDescription = contentDescription,
                size = iconSize,
                tint = resolvedTint,
            )
        }
    }
}

@Composable
fun RuoPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    @DrawableRes leadingIcon: Int? = null,
) {
    val colors = RuoTheme.colors
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && !loading) 0.98f else 1f,
        animationSpec = tween(RuoTheme.motion.duration(RuoTheme.motion.pressMs)),
        label = "primaryButtonScale",
    )
    val bg = if (enabled) colors.ink else colors.surfaceMuted
    val fg = if (enabled) colors.onInk else colors.inkFaint

    Surface(
        modifier = modifier
            .scale(scale)
            .defaultMinSize(minHeight = RuoTheme.spacing.minTouchTarget)
            .clip(RuoTheme.shapes.pill)
            .clickable(
                enabled = enabled && !loading,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        shape = RuoTheme.shapes.pill,
        color = bg,
        contentColor = fg,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = fg,
                )
                Spacer(modifier = Modifier.width(8.dp))
            } else if (leadingIcon != null) {
                RuoIcon(
                    resId = leadingIcon,
                    contentDescription = null,
                    size = 20.dp,
                    tint = fg,
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(
                text = text,
                style = RuoTheme.typography.button,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun RuoSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    @DrawableRes leadingIcon: Int? = null,
    isDestructive: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
) {
    val colors = RuoTheme.colors
    val minContentHeight = (
        RuoTheme.spacing.minTouchTarget -
            contentPadding.calculateTopPadding() -
            contentPadding.calculateBottomPadding()
        ).coerceAtLeast(0.dp)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.98f else 1f,
        animationSpec = tween(RuoTheme.motion.duration(RuoTheme.motion.pressMs)),
        label = "secondaryButtonScale",
    )
    val bg = if (enabled) colors.surface else colors.surfaceMuted
    val fg = when {
        !enabled -> colors.inkFaint
        isDestructive -> colors.error
        else -> colors.ink
    }
    val borderColor = if (isDestructive && enabled) colors.error.copy(alpha = 0.5f) else colors.hairline

    Surface(
        modifier = modifier
            .scale(scale)
            .defaultMinSize(minHeight = RuoTheme.spacing.minTouchTarget)
            .clip(RuoTheme.shapes.pill)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        shape = RuoTheme.shapes.pill,
        color = bg,
        contentColor = fg,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Row(
            modifier = Modifier
                .padding(contentPadding)
                .heightIn(min = minContentHeight),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leadingIcon != null) {
                RuoIcon(
                    resId = leadingIcon,
                    contentDescription = null,
                    size = 20.dp,
                    tint = fg,
                )
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(
                text = text,
                style = RuoTheme.typography.button,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun RuoCard(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(RuoTheme.spacing.cardPadding),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .ruoElevatedSurface(shape = RuoTheme.shapes.card, background = RuoTheme.colors.surface)
            .padding(contentPadding),
        content = content,
    )
}

@Composable
fun RuoSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = title.uppercase(),
        style = RuoTheme.typography.overline,
        color = RuoTheme.colors.inkSoft,
        modifier = modifier.padding(horizontal = 4.dp, vertical = 4.dp),
    )
}

@Composable
fun RuoChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes leadingIcon: Int? = null,
    enabled: Boolean = true,
) {
    val colors = RuoTheme.colors
    val duration = RuoTheme.motion.duration(RuoTheme.motion.toggleMs)
    val bg by animateColorAsState(
        targetValue = when {
            !enabled -> colors.surfaceMuted
            selected -> colors.ink
            else -> colors.surfaceMuted
        },
        animationSpec = tween(duration),
        label = "chipBg",
    )
    val fg by animateColorAsState(
        targetValue = when {
            !enabled -> colors.inkFaint
            selected -> colors.onInk
            else -> colors.ink
        },
        animationSpec = tween(duration),
        label = "chipFg",
    )
    val border = if (selected) null else BorderStroke(1.dp, colors.hairline)

    Surface(
        modifier = modifier
            .defaultMinSize(minHeight = 36.dp)
            .clip(RuoTheme.shapes.pill)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        shape = RuoTheme.shapes.pill,
        color = bg,
        contentColor = fg,
        border = border,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (leadingIcon != null) {
                RuoIcon(
                    resId = leadingIcon,
                    contentDescription = null,
                    size = 16.dp,
                    tint = fg,
                )
            }
            Text(
                text = label,
                style = RuoTheme.typography.chip,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun RuoGroupedList(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .ruoElevatedSurface(shape = RuoTheme.shapes.card, background = RuoTheme.colors.surface)
            .clip(RuoTheme.shapes.card),
        content = content,
    )
}

@Composable
fun RuoGroupedDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier.padding(horizontal = 16.dp),
        thickness = 1.dp,
        color = RuoTheme.colors.hairline,
    )
}

@Composable
fun RuoListRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    value: String? = null,
    subtitle: String? = null,
    @DrawableRes leadingIcon: Int? = null,
    showChevron: Boolean = true,
    isDestructive: Boolean = false,
) {
    val colors = RuoTheme.colors
    val titleColor = if (isDestructive) colors.error else colors.ink
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingIcon != null) {
            RuoIcon(
                resId = leadingIcon,
                contentDescription = null,
                size = 20.dp,
                tint = titleColor,
            )
            Spacer(modifier = Modifier.width(12.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = RuoTheme.typography.rowTitle,
                color = titleColor,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = RuoTheme.typography.body,
                    color = colors.inkSoft,
                )
            }
        }
        if (!value.isNullOrBlank()) {
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = value,
                style = RuoTheme.typography.body,
                color = colors.inkSoft,
            )
        }
        if (showChevron) {
            Spacer(modifier = Modifier.width(8.dp))
            RuoIcon(
                resId = RuoIcons.ChevronRight,
                contentDescription = null,
                size = 18.dp,
                tint = colors.inkSoft,
            )
        }
    }
}

@Composable
fun RuoCheckRow(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    @DrawableRes leadingIcon: Int? = null,
    showSelectionIndicator: Boolean = true,
) {
    val colors = RuoTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingIcon != null) {
            RuoIcon(
                resId = leadingIcon,
                contentDescription = null,
                size = 20.dp,
                tint = colors.ink,
            )
            Spacer(modifier = Modifier.width(12.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = RuoTheme.typography.rowTitle,
                color = if (!showSelectionIndicator && !selected) colors.inkSoft else colors.ink,
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = RuoTheme.typography.body,
                    color = colors.inkSoft,
                )
            }
        }
        if (showSelectionIndicator) {
            Spacer(modifier = Modifier.width(12.dp))
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .background(colors.ink, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    RuoIcon(
                        resId = RuoIcons.Check,
                        contentDescription = null,
                        size = 16.dp,
                        tint = colors.onInk,
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .border(1.5.dp, colors.hairline, CircleShape),
                )
            }
        }
    }
}

@Composable
fun RuoToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    val colors = RuoTheme.colors
    val duration = RuoTheme.motion.duration(RuoTheme.motion.toggleMs)
    val trackColor by animateColorAsState(
        targetValue = if (checked) colors.ink else colors.hairline,
        animationSpec = tween(duration),
        label = "toggleTrack",
    )
    val knobColor = if (checked) colors.onInk else colors.surface
    val knobOffset by animateDpAsState(
        targetValue = if (checked) 20.dp else 2.dp,
        animationSpec = tween(duration),
        label = "toggleKnob",
    )

    Box(
        modifier = modifier
            .defaultMinSize(
                minWidth = RuoTheme.spacing.minTouchTarget,
                minHeight = RuoTheme.spacing.minTouchTarget,
            )
            .semantics {
                if (contentDescription != null) {
                    this.contentDescription = contentDescription
                }
            }
            .clickable(role = Role.Switch) { onCheckedChange(!checked) },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .width(46.dp)
                .height(28.dp)
                .background(trackColor, CircleShape)
                .padding(horizontal = 2.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    .padding(start = knobOffset)
                    .size(22.dp)
                    .background(knobColor, CircleShape),
            )
        }
    }
}

@Composable
fun RuoSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    clearContentDescription: String,
    modifier: Modifier = Modifier,
) {
    val colors = RuoTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 48.dp)
            .background(colors.surfaceMuted, CircleShape)
            .border(1.dp, colors.hairline, CircleShape)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RuoIcon(
            resId = RuoIcons.Search,
            contentDescription = null,
            size = 20.dp,
            tint = colors.inkSoft,
        )
        Spacer(modifier = Modifier.width(10.dp))
        Box(modifier = Modifier.weight(1f)) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    style = RuoTheme.typography.body,
                    color = colors.inkSoft,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = RuoTheme.typography.body.copy(color = colors.ink),
                cursorBrush = SolidColor(colors.ink),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (value.isNotEmpty()) {
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClickLabel = clearContentDescription) {
                        onValueChange("")
                    },
                contentAlignment = Alignment.Center,
            ) {
                RuoIcon(
                    resId = RuoIcons.Close,
                    contentDescription = clearContentDescription,
                    size = 16.dp,
                    tint = colors.inkSoft,
                )
            }
        }
    }
}

@Composable
fun RuoTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    errorText: String? = null,
    enabled: Boolean = true,
    singleLine: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    val colors = RuoTheme.colors
    val borderColor = if (errorText != null) colors.error else colors.hairline

    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 52.dp)
                .background(colors.surfaceMuted, RoundedCornerShape(26.dp))
                .border(1.dp, borderColor, RoundedCornerShape(26.dp))
                .padding(horizontal = 20.dp, vertical = 14.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    style = RuoTheme.typography.bodyLarge,
                    color = colors.inkSoft,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                enabled = enabled,
                singleLine = singleLine,
                textStyle = RuoTheme.typography.bodyLarge.copy(color = colors.ink),
                cursorBrush = SolidColor(colors.ink),
                keyboardOptions = keyboardOptions,
                keyboardActions = keyboardActions,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (!errorText.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = errorText,
                style = RuoTheme.typography.body,
                color = colors.error,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RuoBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = RuoTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        modifier = modifier,
        shape = RuoTheme.shapes.sheet,
        containerColor = colors.surface,
        contentColor = colors.ink,
        scrimColor = colors.scrim,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 8.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .background(colors.hairline, CircleShape),
            )
        },
        content = content,
    )
}

@Composable
fun RuoConfirmDialog(
    title: String,
    message: String,
    confirmText: String,
    dismissText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    isDestructive: Boolean = false,
) {
    val colors = RuoTheme.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RuoTheme.shapes.dialog,
        containerColor = colors.surface,
        titleContentColor = colors.ink,
        textContentColor = colors.inkSoft,
        title = {
            Text(text = title, style = RuoTheme.typography.sectionTitle, color = colors.ink)
        },
        text = {
            Text(text = message, style = RuoTheme.typography.body, color = colors.inkSoft)
        },
        confirmButton = {
            if (isDestructive) {
                RuoSecondaryButton(
                    text = confirmText,
                    onClick = onConfirm,
                    isDestructive = true,
                )
            } else {
                RuoPrimaryButton(
                    text = confirmText,
                    onClick = onConfirm,
                )
            }
        },
        dismissButton = {
            RuoSecondaryButton(
                text = dismissText,
                onClick = onDismiss,
            )
        },
    )
}

@Composable
fun RuoSnackbar(
    message: String,
    modifier: Modifier = Modifier,
) {
    val colors = RuoTheme.colors
    Surface(
        modifier = modifier,
        shape = RuoTheme.shapes.pill,
        color = colors.ink,
        contentColor = colors.onInk,
    ) {
        Text(
            text = message,
            style = RuoTheme.typography.body,
            color = colors.onInk,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
        )
    }
}

@Composable
fun RuoEmptyState(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    showBrandMark: Boolean = true,
) {
    val colors = RuoTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (showBrandMark) {
            RuoIcon(
                resId = RuoIcons.BrandMark,
                contentDescription = null,
                size = 36.dp,
                tint = colors.ink,
            )
            Spacer(modifier = Modifier.height(16.dp))
        }
        Text(
            text = title,
            style = RuoTheme.typography.screenTitle,
            color = colors.ink,
        )
        if (!subtitle.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = subtitle,
                style = RuoTheme.typography.body,
                color = colors.inkSoft,
            )
        }
    }
}

@Composable
fun RuoTypingDots(
    label: String,
    modifier: Modifier = Modifier,
) {
    val colors = RuoTheme.colors
    val reduceMotion = RuoTheme.motion.reduceMotion
    val transition = rememberInfiniteTransition(label = "waitingDots")

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = label,
            style = RuoTheme.typography.body,
            color = colors.inkSoft,
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(3) { index ->
                val dotAlpha = if (reduceMotion) {
                    0.7f
                } else {
                    val anim by transition.animateFloat(
                        initialValue = 0.25f,
                        targetValue = 0.25f,
                        animationSpec = infiniteRepeatable(
                            animation = keyframes {
                                durationMillis = 900
                                0.25f at 0
                                1.0f at (index * 180 + 180)
                                0.25f at (index * 180 + 480)
                            },
                            repeatMode = RepeatMode.Restart,
                        ),
                        label = "dot$index",
                    )
                    anim
                }
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .alpha(dotAlpha)
                        .background(colors.inkSoft, CircleShape),
                )
            }
        }
    }
}
