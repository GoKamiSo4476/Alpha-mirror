package com.example.core.connection

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.core.model.UsbDeviceSummary

/**
 * Real Android USB Host detector for Sony cameras (PC Remote PTP / USB Streaming UVC / Mass Storage),
 * HDMI UVC capture cards, and PTP/MTP cameras from other manufacturers.
 */
class UsbCameraDetector(private val context: Context) {

    val usbManager: UsbManager =
        context.applicationContext.getSystemService(Context.USB_SERVICE) as UsbManager

    private val actionUsbPermission = "${context.packageName}.USB_PERMISSION"
    private var receiver: BroadcastReceiver? = null

    fun scanDevices(): List<UsbDeviceSummary> {
        val deviceMap = usbManager.deviceList ?: return emptyList()
        return deviceMap.values.map { device -> toSummary(device) }
            .sortedWith(
                compareByDescending<UsbDeviceSummary> { it.isSony }
                    .thenByDescending { it.isPtpCamera }
                    .thenByDescending { it.isUvcVideo }
            )
    }

    fun getUsbDevice(deviceName: String): UsbDevice? = usbManager.deviceList?.get(deviceName)

    fun findBestCameraDevice(): UsbDevice? {
        val all = usbManager.deviceList?.values ?: return null
        return all.firstOrNull { isSonyDevice(it) && hasPtpInterface(it) }
            ?: all.firstOrNull { hasPtpInterface(it) }
            ?: all.firstOrNull { hasUvcInterface(it) }
            ?: all.firstOrNull { isSonyDevice(it) }
    }

    fun hasPermission(deviceName: String): Boolean {
        val dev = usbManager.deviceList?.get(deviceName) ?: return false
        return usbManager.hasPermission(dev)
    }

    fun requestPermission(deviceName: String) {
        val device = usbManager.deviceList?.get(deviceName) ?: return
        if (usbManager.hasPermission(device)) return
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_MUTABLE
        } else {
            0
        }
        val pi = PendingIntent.getBroadcast(
            context,
            device.deviceId,
            Intent(actionUsbPermission).setPackage(context.packageName),
            flags,
        )
        usbManager.requestPermission(device, pi)
    }

    fun register(onEvent: (permissionGrantedDevice: UsbDevice?, attachedDevice: UsbDevice?) -> Unit) {
        if (receiver != null) return
        val filter = IntentFilter().apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
            addAction(actionUsbPermission)
        }
        val br = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val action = intent?.action ?: return
                val device = extractUsbDevice(intent)
                when (action) {
                    actionUsbPermission -> {
                        val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                        onEvent(if (granted) device else null, null)
                    }
                    UsbManager.ACTION_USB_DEVICE_ATTACHED -> onEvent(null, device)
                    else -> onEvent(null, null)
                }
            }
        }
        ContextCompat.registerReceiver(
            context,
            br,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        receiver = br
    }

    fun unregister() {
        receiver?.let {
            try {
                context.unregisterReceiver(it)
            } catch (_: Throwable) {
            }
        }
        receiver = null
    }

    @Suppress("DEPRECATION")
    private fun extractUsbDevice(intent: Intent): UsbDevice? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
        } else {
            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
        }
    }

    private fun isSonyDevice(device: UsbDevice): Boolean =
        device.vendorId == SonyPtpUsbClient.SONY_VENDOR_ID

    private fun hasPtpInterface(device: UsbDevice): Boolean {
        if (device.deviceClass == UsbConstants.USB_CLASS_STILL_IMAGE) return true
        for (i in 0 until device.interfaceCount) {
            if (device.getInterface(i).interfaceClass == UsbConstants.USB_CLASS_STILL_IMAGE) return true
        }
        return false
    }

    private fun hasUvcInterface(device: UsbDevice): Boolean {
        if (device.deviceClass == 14) return true
        for (i in 0 until device.interfaceCount) {
            if (device.getInterface(i).interfaceClass == 14) return true
        }
        return false
    }

    private fun toSummary(device: UsbDevice): UsbDeviceSummary {
        val isSony = isSonyDevice(device)
        val hasPtp = hasPtpInterface(device)
        val hasUvc = hasUvcInterface(device)
        var isMassStorage = device.deviceClass == UsbConstants.USB_CLASS_MASS_STORAGE
        var hasBulkVideo = false

        for (i in 0 until device.interfaceCount) {
            val intf = device.getInterface(i)
            if (intf.interfaceClass == UsbConstants.USB_CLASS_MASS_STORAGE) isMassStorage = true
            if (intf.interfaceClass == 14 && intf.interfaceSubclass == 2) {
                for (j in 0 until intf.endpointCount) {
                    val ep = intf.getEndpoint(j)
                    if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK && ep.direction == UsbConstants.USB_DIR_IN) {
                        hasBulkVideo = true
                    }
                }
            }
        }

        val (modeLabel, hint) = when {
            isSony && hasPtp -> "Sony PC Remote (PTP)" to "Sẵn sàng bắt Live View Sony trực tiếp qua cáp USB!"
            isSony && hasUvc && hasBulkVideo -> "Sony USB Streaming (Bulk)" to "Sẵn sàng bắt luồng MJPEG qua USB UVC Bulk."
            isSony && hasUvc -> "Sony USB Streaming (Isoch)" to "Hãy đổi trên Sony: USB Mode → PC Remote để bắt Live View trực tiếp trên Android."
            isSony && isMassStorage -> "Sony Mass Storage (Sai chế độ)" to "Đang ở chế độ đọc thẻ nhớ! Vào Menu Sony → USB Connection → chọn PC Remote."
            isSony -> "Sony USB (Kiểm tra chế độ)" to "Vào Menu Sony → USB → PC Remote & bật PC Remote Function = ON."
            hasUvc && hasBulkVideo -> "UVC Capture (Bulk)" to "Sẵn sàng bắt luồng HDMI-USB trực tiếp."
            hasUvc -> "UVC Capture (Isoch / HAL)" to "Sẽ thử CameraX External HAL (LENS_FACING_EXTERNAL)."
            hasPtp -> "Camera PTP/MTP" to "Nhận diện máy ảnh giao thức PTP."
            else -> "Thiết bị USB" to "Thiết bị không phải nguồn video UVC/PTP."
        }

        return UsbDeviceSummary(
            deviceName = device.deviceName,
            productName = device.productName?.takeIf { it.isNotBlank() }
                ?: if (isSony) "Sony Camera (0x${device.productId.toString(16).uppercase()})"
                else "USB ${device.vendorId.toString(16).uppercase()}:${device.productId.toString(16).uppercase()}",
            manufacturerName = device.manufacturerName?.takeIf { it.isNotBlank() }
                ?: if (isSony) "Sony Corporation" else "Không rõ hãng",
            vendorId = device.vendorId,
            productId = device.productId,
            deviceClass = device.deviceClass,
            isSony = isSony,
            isUvcVideo = hasUvc,
            isPtpCamera = hasPtp,
            isMassStorage = isMassStorage,
            hasBulkVideoEndpoint = hasBulkVideo,
            hasPermission = usbManager.hasPermission(device),
            usbModeLabel = modeLabel,
            hintMessage = hint,
        )
    }
}
