package com.tamerslab.hardware.vpet

/**
 * One attached USB device, with the metadata an adapter picker needs.
 *
 * This is pure data (no Android types) so device selection can be tested on the JVM; the
 * Android class [AcomUsbLink] builds it from `UsbDevice`/`UsbSerialDriver` information.
 *
 * @property deviceId `UsbDevice.getDeviceId()`, the identifier used for [VpetUsbSelection].
 * @property vendorId USB vendor id as reported by the device (never guessed).
 * @property productId USB product id as reported by the device (never guessed).
 * @property deviceName system device name, e.g. `/dev/bus/usb/001/002`.
 * @property manufacturerName manufacturer string when the device exposes it.
 * @property productName product string when the device exposes it.
 * @property hasSerialPort true when a serial driver can be opened for this device (either prober
 *   detected or generic CDC/ACM fallback), false for plain USB devices.
 * @property driverName detected driver name without the `SerialDriver` suffix; null when the
 *   device is only reachable through the generic CDC/ACM fallback.
 */
data class VpetUsbCandidate(
    val deviceId: Int,
    val vendorId: Int,
    val productId: Int,
    val deviceName: String,
    val manufacturerName: String?,
    val productName: String?,
    val hasSerialPort: Boolean,
    val driverName: String?,
)

/**
 * Result of choosing the A-Com adapter among the attached USB devices.
 *
 * There is deliberately no "first candidate" case: when several serial devices are attached the
 * caller must ask the user to pick one and pass it back as `preferredDeviceId`.
 */
sealed interface VpetUsbSelection {
    /** Exactly one candidate matches; it may be opened. */
    data class Selected(val candidate: VpetUsbCandidate) : VpetUsbSelection

    /** Several serial candidates; the caller must ask the user to choose one. */
    data class Ambiguous(val candidates: List<VpetUsbCandidate>) : VpetUsbSelection

    /** No device exposes a serial port. */
    data object None : VpetUsbSelection
}

/**
 * Deterministic A-Com adapter selection (pure Kotlin, unit-tested on the JVM).
 *
 * Rules, in order:
 * 1. Only [VpetUsbCandidate.hasSerialPort] candidates can be selected; the others are ignored.
 * 2. When [preferredDeviceId] matches one of them, exactly that device is returned.
 * 3. Otherwise a single remaining candidate is returned as [VpetUsbSelection.Selected], no
 *    candidates produce [VpetUsbSelection.None], and several produce
 *    [VpetUsbSelection.Ambiguous] sorted by `(vendorId, productId, deviceId)`.
 *
 * The first attached device is never taken silently: without a preference and with more than
 * one serial device the caller must show the list and ask the user.
 *
 * @param candidates devices listed by [AcomUsbLink.candidates] (or any equivalent source).
 * @param preferredDeviceId `UsbDevice.getDeviceId()` chosen by the user, or null for automatic
 *   selection when (and only when) a single serial adapter is attached.
 */
fun selectVpetUsbCandidate(
    candidates: List<VpetUsbCandidate>,
    preferredDeviceId: Int?,
): VpetUsbSelection {
    val serialCandidates = candidates.filter { it.hasSerialPort }
    if (preferredDeviceId != null) {
        val preferred = serialCandidates.firstOrNull { it.deviceId == preferredDeviceId }
        if (preferred != null) return VpetUsbSelection.Selected(preferred)
    }
    return when (serialCandidates.size) {
        0 -> VpetUsbSelection.None
        1 -> VpetUsbSelection.Selected(serialCandidates.single())
        else -> VpetUsbSelection.Ambiguous(serialCandidates.sortedWith(CANDIDATE_ORDER))
    }
}

/** Stable ordering shared by the selector and the picker so lists never reorder randomly. */
private val CANDIDATE_ORDER = compareBy<VpetUsbCandidate>(
    { it.vendorId },
    { it.productId },
    { it.deviceId },
)
