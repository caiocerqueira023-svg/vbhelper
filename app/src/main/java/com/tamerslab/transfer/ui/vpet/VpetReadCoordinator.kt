package com.tamerslab.transfer.ui.vpet

import android.bluetooth.BluetoothDevice
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.tamerslab.domain.vpet.VpetProfile
import com.tamerslab.domain.vpet.VpetReadSnapshot
import com.tamerslab.domain.vpet.VpetWriteCandidate
import com.tamerslab.hardware.vpet.AcomUsbLink
import com.tamerslab.hardware.vpet.BtComLink
import com.tamerslab.hardware.vpet.BtSerieLink
import com.tamerslab.hardware.vpet.ScriptedVpetLink
import com.tamerslab.hardware.vpet.TimerVpetScheduler
import com.tamerslab.hardware.vpet.VpetDeviceTransport
import com.tamerslab.hardware.vpet.VpetLink
import com.tamerslab.hardware.vpet.VpetModel
import com.tamerslab.hardware.vpet.VpetReadFailure
import com.tamerslab.hardware.vpet.VpetReadResult
import com.tamerslab.hardware.vpet.VpetReadSession
import com.tamerslab.hardware.vpet.VpetScheduler
import com.tamerslab.hardware.vpet.VpetSimulator
import com.tamerslab.hardware.vpet.VpetUsbCandidate
import com.tamerslab.hardware.vpet.write.Dm20CopyEncoder
import com.tamerslab.hardware.vpet.write.DocumentedVpetCompatibilityChecker
import com.tamerslab.hardware.vpet.write.VpetCompatibility
import com.tamerslab.hardware.vpet.write.VpetProfileReadBackVerifier
import com.tamerslab.hardware.vpet.write.VpetTransferProfile
import com.tamerslab.hardware.vpet.write.VpetWriteResult
import com.tamerslab.hardware.vpet.write.VpetWriteSession
import com.tamerslab.hardware.vpet.write.toWriteResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

enum class VpetConnectionState { DISCONNECTED, CONNECTING, CONNECTED }

enum class VpetReadState { IDLE, READING, DONE, FAILED }

/**
 * State of the write (transfer back to the device) flow.
 *
 * [SENDING] is the only state in which a transfer is in flight; every other state reflects a
 * reported outcome. Only the separate read-back verification can produce [VERIFIED].
 */
enum class VpetWriteState { IDLE, SENDING, SENT_UNVERIFIED, VERIFIED, MISMATCH, FAILED, UNSUPPORTED }

/**
 * Owns the transport link and the protocol session for the VPet screen.
 *
 * Everything the Compose surface renders is exposed as snapshot state; transport and protocol
 * callbacks arrive on their own threads and are marshalled back to the main dispatcher before an
 * observable state is touched. Links and sessions are tagged with a generation so callbacks from
 * a link or read that the user already replaced/disconnected can never leak into the new one.
 */
class VpetReadCoordinator(
    private val context: Context,
    private val scope: CoroutineScope,
    private val preferences: VpetPreferences,
) {

    var selectedModel by mutableStateOf(preferences.lastModel())
        private set
    var connectionState by mutableStateOf(VpetConnectionState.DISCONNECTED)
        private set
    var connectionMessage by mutableStateOf<String?>(null)
        private set
    var connectedTransport by mutableStateOf<VpetDeviceTransport?>(null)
        private set
    var readState by mutableStateOf(VpetReadState.IDLE)
        private set
    var progress by mutableStateOf(0)
        private set
    var lastStatusLine by mutableStateOf<String?>(null)
        private set
    var protocolLog by mutableStateOf<List<String>>(emptyList())
        private set
    var result by mutableStateOf<VpetReadResult?>(null)
        private set
    var failure by mutableStateOf<VpetReadFailure?>(null)
        private set
    var simulatedRead by mutableStateOf(false)
        private set

    /**
     * Serial-capable USB devices attached while the A-Com choice is ambiguous.
     *
     * Empty unless more than one serial adapter is attached: in that case the panel lists these
     * devices and the user picks the adapter by [connectUsb] device id. Selection is never guessed.
     */
    var usbCandidates by mutableStateOf<List<VpetUsbCandidate>>(emptyList())
        private set

    /** Current state of the write (transfer back) flow; [VpetWriteState.IDLE] when never started. */
    var writeState by mutableStateOf(VpetWriteState.IDLE)
        private set

    /** Human-readable reason for the last write outcome, when the outcome carries one. */
    var writeMessage by mutableStateOf<String?>(null)
        private set

    /** Commands actually handed to the transport by the last write attempt (DigiROM strings). */
    var writeCommands by mutableStateOf<List<String>>(emptyList())
        private set

    /** Transmission progress in percent while [isWriting]. */
    var writeProgress by mutableStateOf(0)
        private set

    /** True when the last send was started with the explicit experimental acknowledgement. */
    var writeIsExperimental by mutableStateOf(false)
        private set

    private var learnedVersions by mutableStateOf(initialLearnedVersions())

    val isConnected: Boolean get() = connectionState == VpetConnectionState.CONNECTED
    val isReading: Boolean get() = readState == VpetReadState.READING
    val canRead: Boolean get() = isConnected && !isReading

    /** True while a write transfer is in flight. */
    val isWriting: Boolean get() = writeState == VpetWriteState.SENDING

    private var link: VpetLink? = null
    private var session: VpetReadSession? = null
    private var scheduler: VpetScheduler? = null
    private var writeScheduler: VpetScheduler? = null
    private var writeSession: VpetWriteSession? = null
    private var writeSent: List<String> = emptyList()
    private var pendingWriteProfile: VpetTransferProfile? = null
    private var awaitingWriteVerification = false
    private var writeGeneration = 0
    private var linkGeneration = 0
    private var readGeneration = 0
    private var closed = false

    fun learnedVersion(model: VpetModel): Int? = learnedVersions[model.wireKey]

    fun selectModel(model: VpetModel) {
        if (isReading || model == selectedModel) return
        selectedModel = model
        preferences.setLastModel(model)
        connectionMessage = null
    }

    /**
     * A-Com USB. The link owns the system permission dialog and reports back through onStatus.
     *
     * When [deviceId] is null the attached USB devices are inspected first: with a single serial
     * adapter the connection is automatic; with several the connection is not guessed and
     * [usbCandidates] is exposed so the UI can ask which adapter is the A-Com.
     */
    fun connectUsb(deviceId: Int? = null) {
        if (isReading) return
        closeLink()
        clearWrite()
        resetReadOutput()
        if (deviceId == null) {
            val serialCandidates = AcomUsbLink.candidates(context.applicationContext)
                .filter { candidate -> candidate.hasSerialPort }
            if (serialCandidates.size > 1) {
                usbCandidates = serialCandidates
                connectionState = VpetConnectionState.DISCONNECTED
                connectionMessage = null
                connectedTransport = null
                simulatedRead = false
                appendLog("[more than one USB serial device attached; pick the A-Com adapter]")
                return
            }
        }
        usbCandidates = emptyList()
        connectionState = VpetConnectionState.CONNECTING
        connectionMessage = null
        connectedTransport = VpetDeviceTransport.USB_ACM
        simulatedRead = false
        val generation = ++linkGeneration
        val usbLink = AcomUsbLink(
            context.applicationContext,
            { line -> if (generation == linkGeneration) handleIncomingLine(line) },
            { connected, message ->
                post { if (generation == linkGeneration) handleLinkStatus(connected, message) }
            },
            preferredDeviceId = deviceId,
        )
        link = usbLink
        runCatching { usbLink.connect() }.onFailure { error ->
            connectionState = VpetConnectionState.DISCONNECTED
            connectedTransport = null
            connectionMessage = error.message
        }
    }

    /** Bluetooth transports (SPP or BLE UART). Permission is requested by the picker before this. */
    fun connectBluetooth(device: BluetoothDevice, transport: VpetDeviceTransport) {
        if (isReading || transport == VpetDeviceTransport.USB_ACM) return
        closeLink()
        clearWrite()
        resetReadOutput()
        connectionState = VpetConnectionState.CONNECTING
        connectionMessage = null
        connectedTransport = transport
        simulatedRead = false
        val generation = ++linkGeneration
        val onLine: (String) -> Unit = { line -> if (generation == linkGeneration) handleIncomingLine(line) }
        val onStatus: (Boolean, String) -> Unit = { connected, message ->
            post { if (generation == linkGeneration) handleLinkStatus(connected, message) }
        }
        runCatching {
            when (transport) {
                VpetDeviceTransport.BLUETOOTH_SPP -> {
                    val spp = BtSerieLink(context.applicationContext, device, onLine, onStatus)
                    link = spp
                    spp.connect()
                }
                VpetDeviceTransport.BLE_UART -> {
                    val ble = BtComLink(context.applicationContext, device, onLine, onStatus)
                    link = ble
                    ble.connect()
                }
                VpetDeviceTransport.USB_ACM -> Unit
            }
        }.onFailure { error ->
            connectionState = VpetConnectionState.DISCONNECTED
            connectedTransport = null
            connectionMessage = error.message
        }
    }

    /** Starts (or restarts) a real read on the current link. Returns false when not connectable. */
    fun startRead(): Boolean {
        if (!isConnected || isReading) return false
        return if (simulatedRead) startSimulatedRead() else {
            val activeLink = link ?: return false
            beginRead(activeLink, selectedModel, simulated = false, schedulerOverride = null)
        }
    }

    /** Debug-only: builds a scripted link and reads a complete simulated answer. */
    fun simulateRead(): Boolean {
        if (isReading) return false
        closeLink()
        resetReadOutput()
        simulatedRead = true
        connectionState = VpetConnectionState.CONNECTED
        connectionMessage = null
        connectedTransport = null
        return startSimulatedRead()
    }

    fun stopRead() {
        val wasReading = isReading
        stopSession()
        if (wasReading) {
            readState = VpetReadState.IDLE
            progress = 0
            appendLog("read stopped")
        }
    }

    fun disconnect() {
        stopRead()
        closeLink()
        clearWrite()
        connectionState = VpetConnectionState.DISCONNECTED
        connectionMessage = null
        connectedTransport = null
        simulatedRead = false
    }

    fun clearResult() {
        result = null
        failure = null
        progress = 0
        if (!isReading) readState = VpetReadState.IDLE
    }

    /**
     * Compatibility verdict for sending [candidate] to the currently selected model.
     *
     * Pure check: it never transmits anything. [VpetCompatibility.Experimental] is the only
     * verdict that can lead to a send, and only with an explicit experimental acknowledgement
     * (see [startWrite]); unsupported/conversion pairs are rejected before the first send.
     */
    fun writeCompatibility(candidate: VpetWriteCandidate): VpetCompatibility =
        DocumentedVpetCompatibilityChecker.check(candidate.profile.toTransferProfile(), selectedModel)

    /**
     * Starts one write attempt for [candidate] towards the currently selected model.
     *
     * Returns false when the prerequisites are missing (no transport link, not connected, or a
     * read/write already in progress). The attempt is asynchronous: [writeState] moves to
     * [VpetWriteState.SENDING] and every outcome is reported through it. The best result a
     * transmission alone can produce is [VpetWriteState.SENT_UNVERIFIED]; only
     * [beginWriteVerification] can reach [VpetWriteState.VERIFIED].
     *
     * [allowExperimental] must only be true after the user explicitly acknowledged that the
     * frame is experimental: the session rejects an experimental verdict otherwise.
     */
    fun startWrite(candidate: VpetWriteCandidate, allowExperimental: Boolean): Boolean {
        val activeLink = link ?: return false
        if (!isConnected || isReading || isWriting) return false
        stopSession()
        resetReadOutput()
        writeGeneration++
        val generation = writeGeneration
        val readScheduler = TimerVpetScheduler()
        writeScheduler = readScheduler
        writeSent = emptyList()
        writeCommands = emptyList()
        writeMessage = null
        writeProgress = 0
        writeIsExperimental = allowExperimental
        writeState = VpetWriteState.SENDING
        pendingWriteProfile = null
        awaitingWriteVerification = false
        val expected = candidate.profile.toTransferProfile()
        val listener = object : VpetWriteSession.Listener {
            override fun onStatus(line: String) {
                post { if (generation == writeGeneration && !closed) appendLog(line) }
            }

            override fun onProgress(percent: Int) {
                post {
                    if (generation == writeGeneration && !closed) {
                        writeProgress = percent.coerceIn(0, 100)
                    }
                }
            }

            override fun onFinished(result: VpetWriteResult) {
                post { if (generation == writeGeneration && !closed) onWriteFinished(result, expected) }
            }
        }
        writeSession = VpetWriteSession(
            targetModel = selectedModel,
            encoder = Dm20CopyEncoder,
            send = { text ->
                // The current transport API has no per-payload acknowledgement, so the session
                // is paced with a scheduled "accepted" callback (WRITE_ACK_DELAY_MS below). That
                // is transport timing only, never device confirmation: the result stays
                // SentUnverified until a read-back verification runs.
                if (generation == writeGeneration && !closed) {
                    val sendFailure = runCatching { activeLink.send(text) }.exceptionOrNull()
                    if (sendFailure != null) {
                        post {
                            if (generation == writeGeneration && !closed) {
                                abortWrite(
                                    "Could not write to the adapter: " +
                                        (sendFailure.message ?: sendFailure.javaClass.simpleName),
                                )
                            }
                        }
                    } else {
                        writeSent = writeSent + text
                        readScheduler.schedule(WRITE_ACK_DELAY_MS) {
                            if (generation == writeGeneration && !closed) {
                                writeSession?.onCommandAccepted()
                            }
                        }
                    }
                }
            },
            scheduler = readScheduler,
            listener = listener,
            compatibility = DocumentedVpetCompatibilityChecker,
            allowExperimental = allowExperimental,
        )
        writeSession?.start(expected)
        return true
    }

    /**
     * Arms the read-back verification for the last [VpetWriteState.SENT_UNVERIFIED] transfer and
     * starts a fresh read on the connected device.
     *
     * When the read finishes [writeState] becomes [VpetWriteState.VERIFIED] or
     * [VpetWriteState.MISMATCH]; a read that cannot be compared leaves it
     * [VpetWriteState.SENT_UNVERIFIED] with the verifier's reason in [writeMessage]. This is the
     * only path that can report a verified transfer.
     */
    fun beginWriteVerification(): Boolean {
        if (pendingWriteProfile == null || !canRead || isWriting) return false
        awaitingWriteVerification = true
        val started = startRead()
        if (!started) awaitingWriteVerification = false
        return started
    }

    /**
     * Clears the write flow and stops a transfer in flight.
     *
     * The session and the write scheduler are stopped/cancelled here, so the UI "Cancel" button
     * really stops the acknowledgement pacing and pending protocol timeouts instead of letting a
     * cancelled attempt complete in the background. Pending state is dropped only; imported data
     * and read results are untouched.
     */
    fun clearWrite() {
        writeGeneration++
        writeSession?.stop()
        writeSession = null
        writeScheduler?.cancelAll()
        writeScheduler = null
        writeSent = emptyList()
        pendingWriteProfile = null
        awaitingWriteVerification = false
        writeState = VpetWriteState.IDLE
        writeMessage = null
        writeCommands = emptyList()
        writeProgress = 0
        writeIsExperimental = false
    }

    fun snapshotFor(result: VpetReadResult): VpetReadSnapshot = VpetReadSnapshot(
        modelKey = result.model.wireKey,
        modelLabel = result.model.displayName,
        version = result.version,
        index = result.index,
        name = result.name,
        stage = result.stage,
        attribute = result.attribute,
        power = result.power,
        payloadHex = result.payloadHex,
        valid = result.checksumValid,
        readAtMillis = System.currentTimeMillis(),
    )

    /** Stops the session, closes the transport and invalidates every pending callback. */
    fun close() {
        if (closed) return
        closed = true
        linkGeneration++
        readGeneration++
        session?.stop()
        session = null
        scheduler?.cancelAll()
        scheduler = null
        clearWrite()
        runCatching { link?.close() }
        link = null
    }

    private fun startSimulatedRead(): Boolean {
        closeLink()
        resetReadOutput()
        val model = selectedModel
        val version = preferences.learnedVersion(model) ?: 0
        val readScheduler = TimerVpetScheduler()
        val scripted = ScriptedVpetLink(
            VpetSimulator.responsesFor(model, version, SIMULATION_INDEX),
            { line -> handleIncomingLine(line) },
            readScheduler,
        )
        link = scripted
        return beginRead(scripted, model, simulated = true, schedulerOverride = readScheduler)
    }

    private fun beginRead(
        activeLink: VpetLink,
        model: VpetModel,
        simulated: Boolean,
        schedulerOverride: VpetScheduler?,
    ): Boolean {
        stopSession()
        resetReadOutput()
        simulatedRead = simulated
        val generation = ++readGeneration
        val readScheduler = schedulerOverride ?: TimerVpetScheduler()
        scheduler = readScheduler
        val listener = object : VpetReadSession.Listener {
            override fun onStatus(line: String) {
                post {
                    if (generation == readGeneration && !closed) {
                        appendLog(line)
                        lastStatusLine = line
                    }
                }
            }

            override fun onProgress(percent: Int) {
                post {
                    if (generation == readGeneration && !closed) {
                        progress = percent.coerceIn(0, 100)
                    }
                }
            }

            override fun onFinished(result: VpetReadResult) {
                post { if (generation == readGeneration && !closed) onReadFinished(result) }
            }

            override fun onFailed(failure: VpetReadFailure) {
                post { if (generation == readGeneration && !closed) onReadFailed(failure) }
            }
        }
        val readSession = VpetReadSession(
            model,
            preferences.learnedVersion(model) ?: 0,
            { text -> activeLink.send(text) },
            readScheduler,
            listener,
        )
        session = readSession
        readState = VpetReadState.READING
        progress = 0
        result = null
        failure = null
        appendLog("read started")
        readSession.start()
        return true
    }

    private fun onReadFinished(result: VpetReadResult) {
        readState = VpetReadState.DONE
        progress = 100
        lastStatusLine = null
        this.result = result
        // Never persist a version learned from an incomplete/invalid payload. The protocol session
        // already rejects those before finishing, so this is a second, app-level barrier.
        if (result.checksumValid) {
            learnedVersions = learnedVersions + (result.model.wireKey to result.version)
            preferences.setLearnedVersion(result.model, result.version)
        }
        appendLog(
            "read complete: version=${result.version} index=${result.index} " +
                "checksum=${if (result.checksumValid) "valid" else "invalid (not stored)"}"
        )
        releaseSessionHandles()
        // A read-back armed by beginWriteVerification() consumes its verdict here. A comparison
        // that cannot be made (different model, hidden species...) stays SENT_UNVERIFIED: the
        // only path to VERIFIED is a confirming read-back.
        if (awaitingWriteVerification) {
            awaitingWriteVerification = false
            val expected = pendingWriteProfile
            if (expected != null) {
                applyWriteResult(VpetProfileReadBackVerifier.verify(expected, result).toWriteResult())
                appendLog("write read-back: ${writeState.name.lowercase()}")
            }
        }
    }

    private fun onReadFailed(failure: VpetReadFailure) {
        readState = VpetReadState.FAILED
        progress = 0
        lastStatusLine = null
        this.failure = failure
        appendLog("read failed: ${failure.javaClass.simpleName}")
        releaseSessionHandles()
        if (awaitingWriteVerification) {
            awaitingWriteVerification = false
            writeMessage =
                "The read-back could not verify the transfer; the device contents are still unconfirmed."
            appendLog("write read-back failed; the transfer stays unverified")
        }
    }

    /**
     * Applies a finished write attempt to the observable state.
     *
     * Only [VpetWriteResult.SentUnverified] keeps the expected profile for a later read-back;
     * every other result is terminal. Callbacks of this attempt are invalidated by bumping the
     * write generation, and the session/scheduler handles are released.
     */
    private fun onWriteFinished(result: VpetWriteResult, expected: VpetTransferProfile) {
        writeCommands = writeSent
        applyWriteResult(result)
        pendingWriteProfile = if (result is VpetWriteResult.SentUnverified) expected else null
        writeSent = emptyList()
        writeGeneration++
        writeScheduler?.cancelAll()
        writeScheduler = null
        writeSession = null
        appendLog("write result: ${writeState.name.lowercase()}")
    }

    /** Maps a protocol-level write result onto the UI state; never invents a verified outcome. */
    private fun applyWriteResult(result: VpetWriteResult) {
        writeProgress = 0
        when (result) {
            VpetWriteResult.CompletedVerified -> {
                writeState = VpetWriteState.VERIFIED
                writeMessage = null
            }
            is VpetWriteResult.SentUnverified -> {
                writeState = VpetWriteState.SENT_UNVERIFIED
                writeMessage = result.reason
            }
            is VpetWriteResult.Failed -> {
                writeState = VpetWriteState.FAILED
                writeMessage = result.reason
            }
            is VpetWriteResult.Unsupported -> {
                writeState = VpetWriteState.UNSUPPORTED
                writeMessage = result.reason
            }
            is VpetWriteResult.VerificationMismatch -> {
                writeState = VpetWriteState.MISMATCH
                writeMessage = result.reasons.joinToString("; ")
            }
        }
    }

    /**
     * Drops a running write after a transport loss and reports it as failed.
     *
     * The generation is bumped first so pending acknowledgements/pacing callbacks are ignored;
     * the session is stopped and the write scheduler cancelled so nothing keeps running.
     */
    private fun abortWrite(reason: String) {
        val wasActive = isWriting
        writeGeneration++
        writeSession?.stop()
        writeSession = null
        writeScheduler?.cancelAll()
        writeScheduler = null
        writeSent = emptyList()
        pendingWriteProfile = null
        awaitingWriteVerification = false
        writeProgress = 0
        if (wasActive) {
            writeState = VpetWriteState.FAILED
            writeMessage = reason
            appendLog("write failed: $reason")
        }
    }

    /** Maps the persisted provenance profile onto the protocol-level transfer view. */
    private fun VpetProfile.toTransferProfile(): VpetTransferProfile = VpetTransferProfile(
        sourceModelKey = sourceModelKey,
        sourceModelLabel = sourceModelLabel,
        sourceVersion = sourceVersion,
        sourceIndex = sourceIndex,
        name = decodedName,
        stage = stage,
        attribute = attribute,
        power = power,
        payloadHex = payloadHex,
        readAtMillis = readAtMillis,
        profileFormatVersion = profileFormatVersion,
    )

    private fun releaseSessionHandles() {
        session = null
        scheduler?.cancelAll()
        scheduler = null
    }

    private fun stopSession() {
        readGeneration++
        session?.stop()
        session = null
        scheduler?.cancelAll()
        scheduler = null
    }

    private fun closeLink() {
        linkGeneration++
        stopSession()
        runCatching { link?.close() }
        link = null
    }

    private fun handleIncomingLine(line: String) {
        post { session?.receiveLine(line) }
    }

    private fun handleLinkStatus(connected: Boolean, message: String) {
        if (closed) return
        val detail = message.takeIf { it.isNotBlank() }
        if (connected) {
            connectionState = VpetConnectionState.CONNECTED
            connectionMessage = detail
            return
        }
        val wasReading = isReading
        if (wasReading) stopSession()
        if (wasReading) {
            readState = VpetReadState.IDLE
            progress = 0
            appendLog("link lost")
        }
        // A lost link also invalidates the write flow: nothing can be confirmed and no read-back
        // can happen on a dead transport.
        if (isWriting) {
            abortWrite("The adapter disconnected before the transfer could be confirmed.")
        } else if (awaitingWriteVerification) {
            awaitingWriteVerification = false
            appendLog("write read-back aborted: link lost")
        }
        connectionState = VpetConnectionState.DISCONNECTED
        connectionMessage = detail
        connectedTransport = null
        simulatedRead = false
    }

    private fun resetReadOutput() {
        result = null
        failure = null
        progress = 0
        readState = VpetReadState.IDLE
        protocolLog = emptyList()
        lastStatusLine = null
    }

    private fun appendLog(line: String) {
        if (line.isBlank()) return
        protocolLog = (protocolLog + line).takeLast(MAX_LOG_LINES)
    }

    private fun initialLearnedVersions(): Map<String, Int> = VpetModel.entries
        .mapNotNull { model -> preferences.learnedVersion(model)?.let { model.wireKey to it } }
        .toMap()

    private fun post(block: () -> Unit) {
        if (closed) return
        scope.launch(Dispatchers.Main.immediate) {
            if (!closed) block()
        }
    }

    private companion object {
        const val MAX_LOG_LINES = 240

        /**
         * Table index used by the debug simulation. Zero is the protocol's "hidden species"
         * slot, so a positive index is needed to exercise the decoded-name/import path.
         */
        const val SIMULATION_INDEX = 4

        /**
         * Delay used to simulate the transport acknowledgement of a written command.
         *
         * Transport pacing only: the current link API has no per-payload acknowledgement, so this
         * delay releases the next command in order. It is **not** a protocol value and is never
         * treated as device confirmation: the transfer result stays
         * [VpetWriteResult.SentUnverified] until a read-back verification runs.
         */
        const val WRITE_ACK_DELAY_MS = 450L
    }
}
