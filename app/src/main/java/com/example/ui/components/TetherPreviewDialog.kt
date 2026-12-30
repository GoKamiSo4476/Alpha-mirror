package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DownloadDone
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.example.core.model.CameraRemoteSettings
import com.example.ui.theme.CardStroke
import com.example.ui.theme.CinemaAmber
import com.example.ui.theme.ElevatedSurface
import com.example.ui.theme.GraphiteSurface
import com.example.ui.theme.LinkEmerald
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.SignalCyan
import com.example.ui.theme.TelemetryTextStyle
import com.example.ui.theme.TelemetryValueStyle
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.io.File
import java.util.Locale

/**
 * Floating darkroom thumbnail toast showing live tether transfer progress and latest received shot.
 */
@Composable
fun TetherStatusPill(
    remote: CameraRemoteSettings,
    onPreviewClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val visible = remote.isReceivingTether || remote.lastTetherFilePath != null
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + slideInHorizontally { it },
        exit = fadeOut() + slideOutHorizontally { it },
        modifier = modifier,
    ) {
        val file = remote.lastTetherFilePath?.let { File(it) }
        val isRaw = remote.lastTetherFileName?.substringAfterLast('.', "")
            ?.lowercase() in setOf("arw", "sr2", "srf", "cr2", "cr3", "nef", "dng", "raw")
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(ObsidianBlack.copy(alpha = 0.88f))
                .border(
                    1.dp,
                    if (remote.isReceivingTether) SignalCyan else LinkEmerald.copy(alpha = 0.85f),
                    RoundedCornerShape(12.dp),
                )
                .clickable(enabled = file != null && !remote.isReceivingTether) { onPreviewClick() }
                .padding(horizontal = 8.dp, vertical = 6.dp)
                .testTag("tether_status_pill"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(ElevatedSurface),
                contentAlignment = Alignment.Center,
            ) {
                if (remote.isReceivingTether) {
                    CircularProgressIndicator(
                        progress = { (remote.tetherProgressPercent / 100f).coerceIn(0.05f, 1f) },
                        strokeWidth = 2.5.dp,
                        color = SignalCyan,
                        modifier = Modifier.size(24.dp),
                    )
                } else if (file != null && file.exists() && !isRaw) {
                    AsyncImage(
                        model = file,
                        contentDescription = remote.lastTetherFileName ?: "Ảnh tether",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Icon(
                        imageVector = if (isRaw) Icons.Outlined.Image else Icons.Outlined.DownloadDone,
                        contentDescription = null,
                        tint = if (isRaw) CinemaAmber else LinkEmerald,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Column(modifier = Modifier.padding(end = 4.dp)) {
                Text(
                    text = if (remote.isReceivingTether) {
                        "Đang nhận ${remote.tetherProgressPercent}%"
                    } else {
                        remote.lastTetherFileName ?: "Ảnh tether"
                    },
                    style = TelemetryValueStyle.copy(fontSize = 11.sp),
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val sizeLabel = if (remote.lastTetherSizeKb >= 1024) {
                    String.format(Locale.US, "%.1f MB", remote.lastTetherSizeKb / 1024f)
                } else {
                    "${remote.lastTetherSizeKb} KB"
                }
                Text(
                    text = if (remote.isReceivingTether) {
                        "USB Tethering..."
                    } else {
                        "$sizeLabel • ${if (remote.lastTetherSavedToGallery) "Đã lưu Thư viện" else "Chạm để xem"}"
                    },
                    style = TelemetryTextStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.Medium),
                    color = if (remote.isReceivingTether) SignalCyan else LinkEmerald,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Full darkroom quick-review modal for tethered images or saved snapshots.
 */
@Composable
fun TetherQuickReviewDialog(
    filePath: String,
    title: String,
    meta: String,
    onDismiss: () -> Unit,
) {
    val file = File(filePath)
    val isRaw = title.substringAfterLast('.', "")
        .lowercase() in setOf("arw", "sr2", "srf", "cr2", "cr3", "nef", "dng", "raw")

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(GraphiteSurface)
                .border(1.dp, CardStroke, RoundedCornerShape(18.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = meta,
                        style = TelemetryTextStyle.copy(fontSize = 10.sp),
                        color = SignalCyan,
                    )
                }
                IconButton(onClick = onDismiss, modifier = Modifier.testTag("tether_review_close_btn")) {
                    Icon(Icons.Outlined.Close, contentDescription = "Đóng xem ảnh", tint = TextPrimary)
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(3f / 2f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black),
                contentAlignment = Alignment.Center,
            ) {
                if (file.exists() && !isRaw) {
                    AsyncImage(
                        model = file,
                        contentDescription = title,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(16.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Image,
                            contentDescription = null,
                            tint = CinemaAmber,
                            modifier = Modifier.size(40.dp),
                        )
                        Text(
                            text = if (isRaw) {
                                "Tệp RAW gốc đã được chuyển về điện thoại.\nKiểm tra trong Downloads / CineLink Tether."
                            } else {
                                "Không tìm thấy tệp ảnh cục bộ."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(containerColor = CinemaAmber, contentColor = ObsidianBlack),
                    modifier = Modifier.height(48.dp),
                ) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Xong")
                    Spacer(modifier = Modifier.width(4.dp))
                }
            }
        }
    }
}
