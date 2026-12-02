package com.tamerslab.hardware.vpet

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.nio.charset.StandardCharsets
import java.util.UUID

/**
 * BTCom adapter over BLE, using the Nordic UART Service, ported from the recovered `BtCom`
 * class:
 * - service `6e400001-b5a3-f393-e0a9-e50e24dcca9e`;
 * - write characteristic (phone -> adapter) `6e400002-…`;
 * - notify characteristic (adapter -> phone) `6e400003-…`, enabled through the standard CCCD;
 * - 20-byte write chunks queued with `WRITE_TYPE_NO_RESPONSE`, retried after 60 ms.
 *
 * Readiness is only advertised after `onDescriptorWrite` confirms the CCCD write with
 * `GATT_SUCCESS`: the recovered class reported "connected" as soon as the descriptor write was
 * requested, so the first command could race the notification setup. Any failure in
 * `onServicesDiscovered`, `setCharacteristicNotification` or the descriptor write tears the
 * connection down and reports an error instead of leaving the link "ready".
 *
 * Chunk sequencing lives in [BleChunkSequencer]: when the 60 ms watchdog expires it asks the
 * sequencer to retry the same chunk (with a fresh generation, so the stale callback is ignored)
 * instead of assuming the chunk was delivered and skipping it.
 *
 * `onLine` is invoked from the Bluetooth callback thread; `onStatus` is posted to the main thread.
 */
@SuppressLint("MissingPermission")
class BtComLink(
    context: Context,
    private val device: BluetoothDevice,
    onLine: (String) -> Unit,
    private val onStatus: (connected: Boolean, message: String) -> Unit,
) : VpetLink {

    private val context: Context = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val lines = LineAccumulator(onLine)

    private var gatt: BluetoothGatt? = null
    private var rxCharacteristic: BluetoothGattCharacteristic? = null
    private var ready = false
    private var closed = false

    /** True only after `setCharacteristicNotification(tx, true)` returned true. */
    private var notificationsEnabled = false

    /** Generation of the write currently handed to the stack; late callbacks carry another one. */
    private var pendingWriteGeneration = 0

    /** Serialises the 20-byte chunks and retries; the adapter only feeds platform events. */
    private val sequencer = BleChunkSequencer(
        chunkSize = CHUNK_SIZE,
        listener = object : BleChunkSequencer.Listener {
            override fun onWrite(chunk: ByteArray, generation: Int) {
                startChunkWrite(chunk, generation)
            }

            override fun onFailure(message: String) {
                failConnection(message)
            }
        },
    )

    /**
     * Safety net for `WRITE_TYPE_NO_RESPONSE`: if the stack does not deliver
     * onCharacteristicWrite within 60 ms, retry the same chunk through the sequencer instead of
     * pretending it was delivered.
     */
    private val writeWatchdog = Runnable { sequencer.onTimeout() }

    /** Starts the GATT connection; the session may only send after onStatus(true, …). */
    @Suppress("DEPRECATION")
    fun connect() {
        closed = false
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = manager?.adapter
        if (adapter == null || !adapter.isEnabled) {
            onStatus(false, "Turn on the phone Bluetooth and try again.")
            return
        }
        releaseGatt()
        sequencer.reset()
        ready = false
        notificationsEnabled = false
        mainHandler.post { onStatus(false, "Connecting to the BTCom...") }
        gatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
    }

    override fun send(text: String) {
        if (closed) return
        val bytes = text.toByteArray(StandardCharsets.ISO_8859_1)
        mainHandler.post {
            if (closed) return@post
            sequencer.enqueue(bytes)
        }
    }

    override fun close() {
        closed = true
        ready = false
        notificationsEnabled = false
        mainHandler.removeCallbacks(writeWatchdog)
        sequencer.onDisconnected()
        releaseGatt()
    }

    /** True once the UART service was found and the CCCD write completed successfully. */
    fun isConnected(): Boolean = ready

    private fun releaseGatt() {
        mainHandler.removeCallbacks(writeWatchdog)
        val connection = gatt ?: return
        gatt = null
        rxCharacteristic = null
        runCatching { connection.disconnect() }
        runCatching { connection.close() }
    }

    /** Reports a definitive setup/transport failure and tears the GATT connection down. */
    private fun failConnection(message: String) {
        ready = false
        notificationsEnabled = false
        onStatus(false, message)
        releaseGatt()
    }

    /** Adapter side of the sequencer: writes one chunk and arms the watchdog. */
    private fun startChunkWrite(chunk: ByteArray, generation: Int) {
        if (closed) return
        val connection = gatt
        val characteristic = rxCharacteristic
        if (connection == null || characteristic == null) {
            // The link is not usable anymore: report it instead of dropping the chunk silently.
            mainHandler.post { sequencer.onWriteCompleted(WriteOutcome.FAILURE, generation) }
            return
        }
        pendingWriteGeneration = generation
        mainHandler.removeCallbacks(writeWatchdog)
        mainHandler.postDelayed(writeWatchdog, RETRY_DELAY_MS)
        val started = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                connection.writeCharacteristic(
                    characteristic,
                    chunk,
                    BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE,
                ) == BluetoothStatusCodes.SUCCESS
            } else {
                @Suppress("DEPRECATION")
                characteristic.value = chunk
                @Suppress("DEPRECATION")
                characteristic.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                @Suppress("DEPRECATION")
                connection.writeCharacteristic(characteristic)
            }
        } catch (error: RuntimeException) {
            false
        }
        if (!started) {
            // The stack refused the write: let the sequencer retry the same chunk, never skip it.
            mainHandler.removeCallbacks(writeWatchdog)
            mainHandler.postDelayed({
                if (!closed) sequencer.onWriteCompleted(WriteOutcome.FAILURE, generation)
            }, RETRY_DELAY_MS)
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {

        override fun onConnectionStateChange(connection: BluetoothGatt, status: Int, newState: Int) {
            mainHandler.post {
                if (closed || connection !== gatt) return@post
                when (newState) {
                    BluetoothProfile.STATE_CONNECTED -> connection.discoverServices()
                    BluetoothProfile.STATE_DISCONNECTED -> {
                        val wasReady = ready
                        ready = false
                        notificationsEnabled = false
                        mainHandler.removeCallbacks(writeWatchdog)
                        sequencer.onDisconnected()
                        releaseGatt()
                        onStatus(
                            false,
                            if (wasReady) "The BTCom disconnected." else "Could not connect to the BTCom.",
                        )
                    }
                }
            }
        }

        override fun onServicesDiscovered(connection: BluetoothGatt, status: Int) {
            mainHandler.post {
                if (closed || connection !== gatt) return@post
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    failConnection("Could not discover the BTCom services. Try again.")
                    return@post
                }
                val service = connection.getService(NUS)
                val rx = service?.getCharacteristic(RX)
                val tx = service?.getCharacteristic(TX)
                if (service == null || rx == null || tx == null) {
                    failConnection("That device is not a BTCom (no UART service).")
                    return@post
                }
                rxCharacteristic = rx
                if (!connection.setCharacteristicNotification(tx, true)) {
                    failConnection("Could not enable notifications on the BTCom.")
                    return@post
                }
                notificationsEnabled = true
                val descriptor = tx.getDescriptor(CCCD)
                if (descriptor == null) {
                    failConnection("That device is not a BTCom (no notification descriptor).")
                    return@post
                }
                val started = try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        connection.writeDescriptor(
                            descriptor,
                            BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE,
                        ) == BluetoothStatusCodes.SUCCESS
                    } else {
                        @Suppress("DEPRECATION")
                        descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                        @Suppress("DEPRECATION")
                        connection.writeDescriptor(descriptor)
                    }
                } catch (error: RuntimeException) {
                    false
                }
                if (!started) {
                    failConnection("Could not enable notifications on the BTCom.")
                    return@post
                }
                // Not ready yet: onDescriptorWrite confirms the CCCD write before any command.
            }
        }

        override fun onDescriptorWrite(
            connection: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int,
        ) {
            mainHandler.post {
                if (closed || connection !== gatt) return@post
                if (descriptor.uuid != CCCD) return@post
                if (status != BluetoothGatt.GATT_SUCCESS || !notificationsEnabled) {
                    failConnection("Could not enable notifications on the BTCom. Try again.")
                    return@post
                }
                ready = true
                onStatus(true, "BTCom connected. Tap Read and put your Vpet in BATTLE.")
            }
        }

        override fun onCharacteristicWrite(
            connection: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int,
        ) {
            mainHandler.post {
                if (closed || connection !== gatt || characteristic.uuid != RX) return@post
                val outcome = if (status == BluetoothGatt.GATT_SUCCESS) {
                    WriteOutcome.SUCCESS
                } else {
                    WriteOutcome.FAILURE
                }
                sequencer.onWriteCompleted(outcome, pendingWriteGeneration)
            }
        }

        @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
        override fun onCharacteristicChanged(
            connection: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
        ) {
            if (characteristic.uuid != TX) return
            @Suppress("DEPRECATION")
            val value = characteristic.value ?: return
            lines.append(String(value, StandardCharsets.ISO_8859_1))
        }

        override fun onCharacteristicChanged(
            connection: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
        ) {
            if (characteristic.uuid != TX) return
            lines.append(String(value, StandardCharsets.ISO_8859_1))
        }
    }

    companion object {
        /** Nordic UART Service. */
        val NUS: UUID = UUID.fromString("6e400001-b5a3-f393-e0a9-e50e24dcca9e")

        /** Phone-to-adapter write characteristic. */
        val RX: UUID = UUID.fromString("6e400002-b5a3-f393-e0a9-e50e24dcca9e")

        /** Adapter-to-phone notify characteristic. */
        val TX: UUID = UUID.fromString("6e400003-b5a3-f393-e0a9-e50e24dcca9e")

        /** Standard Client Characteristic Configuration Descriptor. */
        val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

        private const val CHUNK_SIZE = 20
        private const val RETRY_DELAY_MS = 60L
    }
}
