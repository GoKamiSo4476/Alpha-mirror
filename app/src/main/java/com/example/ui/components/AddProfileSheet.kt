package com.example.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.core.data.CameraProfileEntity
import com.example.core.model.SourceProtocol
import com.example.ui.theme.CinemaAmber
import com.example.ui.theme.CinemaAmberDim
import com.example.ui.theme.ElevatedSurface
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.TextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddProfileSheet(
    editingProfile: CameraProfileEntity? = null,
    onDismiss: () -> Unit,
    onSave: (CameraProfileEntity) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val protocols = listOf(
        SourceProtocol.SONY_USB_PTP,
        SourceProtocol.SONY_REMOTE,
        SourceProtocol.CANON_CCAPI,
        SourceProtocol.MJPEG_HTTP,
        SourceProtocol.HTTP_SNAPSHOT,
        SourceProtocol.CAMERAX_UVC,
    )
    val initialProto = editingProfile?.let {
        runCatching { SourceProtocol.valueOf(it.protocol) }.getOrDefault(SourceProtocol.SONY_USB_PTP)
    } ?: SourceProtocol.SONY_USB_PTP

    var selectedProtocol by remember { mutableStateOf(initialProto) }
    var name by remember { mutableStateOf(editingProfile?.name ?: "") }
    var host by remember { mutableStateOf(editingProfile?.host ?: "192.168.122.1") }
    var port by remember { mutableStateOf((editingProfile?.port ?: initialProto.defaultPort).toString()) }
    var path by remember { mutableStateOf(editingProfile?.streamPath ?: initialProto.defaultPath) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ElevatedSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = if (editingProfile == null) "Thêm cấu hình máy ảnh" else "Chỉnh sửa cấu hình",
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                text = selectedProtocol.description,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                protocols.forEach { proto ->
                    FilterChip(
                        selected = selectedProtocol == proto,
                        onClick = {
                            selectedProtocol = proto
                            if (editingProfile == null) {
                                port = proto.defaultPort.toString()
                                path = proto.defaultPath
                                host = when (proto) {
                                    SourceProtocol.SONY_REMOTE -> "192.168.122.1"
                                    SourceProtocol.CANON_CCAPI -> "192.168.1.1"
                                    SourceProtocol.CAMERAX_UVC -> "local"
                                    else -> "192.168.0.10"
                                }
                            }
                        },
                        label = { Text(proto.shortLabel) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CinemaAmberDim,
                            selectedLabelColor = CinemaAmber,
                        ),
                    )
                }
            }

            OutlinedTextField(
                value = name,
                onValueChange = { name = it; errorMsg = null },
                label = { Text("Tên máy ảnh / cấu hình") },
                placeholder = { Text("Ví dụ: Sony A7IV Rig A") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("profile_name_input"),
            )

            if (selectedProtocol != SourceProtocol.CAMERAX_UVC && selectedProtocol != SourceProtocol.SONY_USB_PTP) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it; errorMsg = null },
                        label = { Text("Địa chỉ IP") },
                        placeholder = { Text("192.168.122.1") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1.8f)
                            .testTag("profile_host_input"),
                    )
                    OutlinedTextField(
                        value = port,
                        onValueChange = { port = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Cổng") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .weight(0.9f)
                            .testTag("profile_port_input"),
                    )
                }

                OutlinedTextField(
                    value = path,
                    onValueChange = { path = it },
                    label = { Text("Đường dẫn luồng (Stream Path)") },
                    placeholder = { Text("/video hoặc /liveview/liveviewstream") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("profile_path_input"),
                )
            }

            errorMsg?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            Spacer(modifier = Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                ) {
                    Text("Hủy")
                }
                Button(
                    onClick = {
                        val isLocalUsb = selectedProtocol == SourceProtocol.CAMERAX_UVC ||
                            selectedProtocol == SourceProtocol.SONY_USB_PTP
                        val trimmedName = name.trim().ifBlank { selectedProtocol.displayName }
                        val trimmedHost = host.trim()
                        if (!isLocalUsb && trimmedHost.isEmpty()) {
                            errorMsg = "Vui lòng nhập địa chỉ IP máy ảnh."
                            return@Button
                        }
                        onSave(
                            CameraProfileEntity(
                                id = editingProfile?.id ?: 0L,
                                name = trimmedName,
                                protocol = selectedProtocol.name,
                                host = if (isLocalUsb) "usb" else trimmedHost,
                                port = port.toIntOrNull() ?: selectedProtocol.defaultPort,
                                streamPath = if (isLocalUsb) "" else path.trim(),
                                isDefault = editingProfile?.isDefault ?: false,
                                lastConnectedAt = editingProfile?.lastConnectedAt ?: 0L,
                            )
                        )
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = CinemaAmber,
                        contentColor = ObsidianBlack,
                    ),
                    modifier = Modifier
                        .weight(1.3f)
                        .height(48.dp)
                        .testTag("save_profile_button"),
                ) {
                    Text("Lưu cấu hình")
                }
            }
        }
    }
}
