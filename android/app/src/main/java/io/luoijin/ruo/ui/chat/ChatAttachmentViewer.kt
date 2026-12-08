package io.luoijin.ruo.ui.chat

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.graphics.createBitmap
import io.luoijin.ruo.R
import io.luoijin.ruo.core.ui.components.RuoIcon
import io.luoijin.ruo.core.ui.components.RuoIcons
import io.luoijin.ruo.core.ui.components.RuoPrimaryButton
import io.luoijin.ruo.core.ui.components.RuoRoundIconButton
import io.luoijin.ruo.core.ui.components.RuoSecondaryButton
import io.luoijin.ruo.core.ui.theme.RuoTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlin.math.ceil
import kotlin.math.max

@Composable
internal fun ChatAttachmentPreview(
    attachment: ChatAttachmentUi,
    viewModel: ChatViewModel,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    thumbnailSize: Dp? = null,
) {
    val colors = RuoTheme.colors
    val cacheId = attachment.cacheId
    if (attachment.mimeType.startsWith("image/")) {
        var image by remember(attachment.attachmentId) { mutableStateOf<ImageBitmap?>(null) }
        LaunchedEffect(attachment.attachmentId, cacheId) {
            try {
                val bytes = viewModel.loadAttachment(attachment.attachmentId, cacheId)
                image = bytes?.let {
                    withContext(Dispatchers.IO) {
                        BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap()
                    }
                }
            } catch (_: IOException) {
                image = null
            }
        }
        Box(
            modifier = modifier
                .then(
                    if (thumbnailSize == null) {
                        Modifier.widthIn(max = 280.dp).height(168.dp)
                    } else {
                        Modifier.size(thumbnailSize)
                    },
                )
                .clip(RoundedCornerShape(18.dp))
                .background(colors.surfaceMuted)
                .clickable(role = Role.Button, onClick = onOpen),
            contentAlignment = Alignment.Center,
        ) {
            if (image != null) {
                Image(
                    bitmap = requireNotNull(image),
                    contentDescription = attachment.name,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            } else {
                RuoIcon(
                    resId = RuoIcons.Photos,
                    contentDescription = null,
                    tint = colors.inkSoft,
                    size = 28.dp,
                )
            }
        }
    } else {
        Row(
            modifier = modifier
                .widthIn(max = 280.dp)
                .clip(RuoTheme.shapes.pill)
                .background(colors.surfaceMuted)
                .clickable(
                    enabled = attachment.mimeType == "application/pdf" && attachment.attachmentId.isNotBlank(),
                    role = Role.Button,
                    onClick = onOpen,
                )
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RuoIcon(resId = RuoIcons.Files, contentDescription = null, size = 18.dp, tint = colors.inkSoft)
            Text(
                text = attachment.name,
                style = RuoTheme.typography.chip,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun ChatAttachmentViewer(
    attachment: ChatAttachmentUi,
    viewModel: ChatViewModel,
    onClose: () -> Unit,
    onDownload: () -> Unit,
    onCopyText: () -> Unit,
    onExportPdf: () -> Unit,
) {
    val colors = RuoTheme.colors
    val cacheId = attachment.cacheId
    var fileBytes by remember(attachment.attachmentId) { mutableStateOf<ByteArray?>(null) }
    var loadFailed by remember(attachment.attachmentId) { mutableStateOf(false) }
    LaunchedEffect(attachment.attachmentId, cacheId) {
        try {
            fileBytes = viewModel.loadAttachment(attachment.attachmentId, cacheId)
            loadFailed = fileBytes == null
        } catch (_: IOException) {
            loadFailed = true
        }
    }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.canvas)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (attachment.mimeType.startsWith("image/")) {
                    ViewerIconButton(
                        icon = RuoIcons.Close,
                        description = stringResource(R.string.cd_close_attachment_viewer),
                        onClick = onClose,
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    ViewerIconButton(
                        icon = RuoIcons.Download,
                        description = stringResource(R.string.cd_download_attachment),
                        onClick = onDownload,
                        enabled = attachment.attachmentId.isNotBlank(),
                    )
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                    ViewerIconButton(
                        icon = RuoIcons.Download,
                        description = stringResource(R.string.cd_download_attachment),
                        onClick = onDownload,
                        enabled = attachment.attachmentId.isNotBlank(),
                    )
                    ViewerIconButton(
                        icon = RuoIcons.Close,
                        description = stringResource(R.string.cd_close_attachment_viewer),
                        onClick = onClose,
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = attachment.name,
                style = RuoTheme.typography.rowTitle,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(10.dp))

            when {
                loadFailed -> AttachmentPreviewError()
                fileBytes == null -> Box(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = colors.ink)
                }
                attachment.mimeType.startsWith("image/") -> {
                    val bitmap by produceState<ImageBitmap?>(null, fileBytes) {
                        val bytes = fileBytes ?: return@produceState
                        value = withContext(Dispatchers.IO) {
                            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                        }
                    }
                    if (bitmap == null) {
                        AttachmentPreviewError(Modifier.weight(1f).fillMaxWidth())
                    } else {
                        Image(
                            bitmap = requireNotNull(bitmap),
                            contentDescription = attachment.name,
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentScale = ContentScale.Fit,
                        )
                    }
                }
                attachment.mimeType == "application/pdf" -> {
                    PdfAttachmentPages(
                        attachmentId = attachment.attachmentId,
                        bytes = requireNotNull(fileBytes),
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    )
                }
                else -> AttachmentPreviewError(Modifier.weight(1f).fillMaxWidth())
            }

            Spacer(modifier = Modifier.height(12.dp))
            if (attachment.mimeType.startsWith("image/")) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    RuoSecondaryButton(
                        text = stringResource(R.string.attachment_copy_text),
                        onClick = onCopyText,
                        modifier = Modifier.weight(1f),
                        enabled = attachment.attachmentId.isNotBlank(),
                    )
                    RuoPrimaryButton(
                        text = stringResource(R.string.export_pdf),
                        onClick = onExportPdf,
                        modifier = Modifier.weight(1f),
                        enabled = attachment.attachmentId.isNotBlank(),
                    )
                }
            } else if (attachment.mimeType == "application/pdf") {
                RuoSecondaryButton(
                    text = stringResource(R.string.attachment_copy_text),
                    onClick = onCopyText,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = attachment.attachmentId.isNotBlank(),
                )
            }
        }
    }
}

@Composable
private fun ViewerIconButton(
    icon: Int,
    description: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    RuoRoundIconButton(
        iconRes = icon,
        contentDescription = description,
        onClick = onClick,
        enabled = enabled,
        visualSize = 42.dp,
        iconSize = 20.dp,
        containerColor = RuoTheme.colors.surfaceMuted,
        contentColor = RuoTheme.colors.ink,
    )
}

@Composable
private fun AttachmentPreviewError(
    modifier: Modifier = Modifier,
    messageRes: Int = R.string.attachment_preview_failed,
) {
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(messageRes),
            style = RuoTheme.typography.body,
            color = RuoTheme.colors.inkSoft,
        )
    }
}

@Composable
private fun PdfAttachmentPages(
    attachmentId: String,
    bytes: ByteArray,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val pageCount by produceState<Int?>(null, attachmentId) {
        value = withContext(Dispatchers.IO) {
            try {
                withTemporaryPdf(context.cacheDir, bytes) { renderer -> renderer.pageCount }
            } catch (_: IOException) {
                0
            } catch (_: IllegalArgumentException) {
                0
            } catch (_: IllegalStateException) {
                0
            }
        }
    }
    when {
        pageCount == null -> Box(modifier, contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = RuoTheme.colors.ink)
        }
        pageCount == 0 -> AttachmentPreviewError(
            modifier = modifier,
            messageRes = R.string.attachment_pdf_preview_unavailable,
        )
        else -> LazyColumn(
            modifier = modifier,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items((0 until requireNotNull(pageCount)).toList()) { pageIndex ->
                val bitmap by produceState<ImageBitmap?>(null, attachmentId, pageIndex) {
                    value = withContext(Dispatchers.IO) {
                        try {
                            renderPdfPage(context.cacheDir, bytes, pageIndex)?.asImageBitmap()
                        } catch (_: IOException) {
                            null
                        } catch (_: IllegalArgumentException) {
                            null
                        } catch (_: IllegalStateException) {
                            null
                        }
                    }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (bitmap != null) {
                        Image(
                            bitmap = requireNotNull(bitmap),
                            contentDescription = null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(RuoTheme.colors.surface),
                            contentScale = ContentScale.FillWidth,
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(240.dp)
                                .background(RuoTheme.colors.surfaceMuted),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(color = RuoTheme.colors.ink)
                        }
                    }
                    Text(
                        text = stringResource(R.string.attachment_page_indicator, pageIndex + 1, requireNotNull(pageCount)),
                        style = RuoTheme.typography.caption,
                        color = RuoTheme.colors.inkSoft,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }
    }
}

private fun renderPdfPage(cacheDirectory: File, bytes: ByteArray, pageIndex: Int): Bitmap? =
    withTemporaryPdf(cacheDirectory, bytes) { renderer ->
        if (pageIndex !in 0 until renderer.pageCount) return@withTemporaryPdf null
        val page = renderer.openPage(pageIndex)
        try {
            val scale = (MAX_PDF_PREVIEW_EDGE.toFloat() / max(page.width, page.height)).coerceAtMost(1f)
            val bitmap = createBitmap(
                ceil(page.width * scale).toInt().coerceAtLeast(1),
                ceil(page.height * scale).toInt().coerceAtLeast(1),
                Bitmap.Config.ARGB_8888,
            )
            Canvas(bitmap).drawColor(android.graphics.Color.WHITE)
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            bitmap
        } finally {
            page.close()
        }
    }

private fun <T> withTemporaryPdf(
    cacheDirectory: File,
    bytes: ByteArray,
    action: (PdfRenderer) -> T,
): T {
    val file = File(cacheDirectory, "pdf-preview-${UUID.randomUUID()}.pdf")
    try {
        file.outputStream().use { it.write(bytes) }
        val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        return try {
            val renderer = PdfRenderer(descriptor)
            try {
                action(renderer)
            } finally {
                renderer.close()
            }
        } finally {
            descriptor.close()
        }
    } finally {
        if (file.exists() && !file.delete()) {
            throw IOException("Could not remove temporary PDF preview")
        }
    }
}

private const val MAX_PDF_PREVIEW_EDGE = 1400
