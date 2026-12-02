package com.tamerslab.hardware.vpet

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** JVM tests for the deterministic A-Com USB adapter selection. */
class VpetUsbCandidatesTest {

    private fun candidate(
        deviceId: Int,
        vendorId: Int = 0x1A86,
        productId: Int = 0x7523,
        hasSerialPort: Boolean = true,
        manufacturerName: String? = null,
        productName: String? = null,
    ) = VpetUsbCandidate(
        deviceId = deviceId,
        vendorId = vendorId,
        productId = productId,
        deviceName = "/dev/bus/usb/001/$deviceId",
        manufacturerName = manufacturerName,
        productName = productName,
        hasSerialPort = hasSerialPort,
        driverName = if (hasSerialPort) "Ch34x" else null,
    )

    private fun select(
        candidates: List<VpetUsbCandidate>,
        preferredDeviceId: Int? = null,
    ): VpetUsbSelection = selectVpetUsbCandidate(candidates, preferredDeviceId)

    @Test
    fun singleSerialCandidateIsSelected() {
        val device = candidate(deviceId = 7)
        assertEquals(VpetUsbSelection.Selected(device), select(listOf(device)))
    }

    @Test
    fun noCandidatesIsNone() {
        assertEquals(VpetUsbSelection.None, select(emptyList()))
    }

    @Test
    fun severalCandidatesWithoutPreferenceAreAmbiguousAndSorted() {
        val ch340 = candidate(deviceId = 9, vendorId = 0x1A86, productId = 0x7523)
        val cp210x = candidate(deviceId = 3, vendorId = 0x10C4, productId = 0xEA60)

        val selection = select(listOf(ch340, cp210x))

        val ambiguous = selection as VpetUsbSelection.Ambiguous
        assertEquals("(vendorId, productId, deviceId) order", listOf(cp210x, ch340), ambiguous.candidates)
    }

    @Test
    fun ambiguousOrderIsDeterministicByVendorProductAndDevice() {
        val first = candidate(deviceId = 5, vendorId = 0x0403, productId = 0x6001)
        val second = candidate(deviceId = 2, vendorId = 0x0403, productId = 0x6001)
        val third = candidate(deviceId = 1, vendorId = 0x0403, productId = 0x6001)
        val fourth = candidate(deviceId = 9, vendorId = 0x1A86, productId = 0x55D4)

        val ambiguous = select(listOf(fourth, first, third, second)) as VpetUsbSelection.Ambiguous

        assertEquals(listOf(third, second, first, fourth), ambiguous.candidates)
    }

    @Test
    fun preferenceSelectsExactlyThatDeviceEvenWhenAmbiguous() {
        val first = candidate(deviceId = 1)
        val second = candidate(deviceId = 2)

        assertEquals(VpetUsbSelection.Selected(second), select(listOf(first, second), preferredDeviceId = 2))
    }

    @Test
    fun missingPreferenceFallsBackToTheAttachedCandidates() {
        val first = candidate(deviceId = 1)
        val second = candidate(deviceId = 2)

        val ambiguous = select(listOf(first, second), preferredDeviceId = 99) as VpetUsbSelection.Ambiguous

        assertEquals(2, ambiguous.candidates.size)
    }

    @Test
    fun missingPreferenceWithOneCandidateSelectsIt() {
        val only = candidate(deviceId = 1)
        assertEquals(VpetUsbSelection.Selected(only), select(listOf(only), preferredDeviceId = 99))
    }

    @Test
    fun missingPreferenceWithNoCandidatesIsNone() {
        assertEquals(VpetUsbSelection.None, select(emptyList(), preferredDeviceId = 99))
    }

    @Test
    fun devicesWithoutSerialPortAreIgnored() {
        val serial = candidate(deviceId = 1)
        val keyboard = candidate(deviceId = 2, hasSerialPort = false)

        assertEquals(VpetUsbSelection.Selected(serial), select(listOf(keyboard, serial)))
        assertEquals(VpetUsbSelection.None, select(listOf(keyboard)))
    }

    @Test
    fun preferenceForANonSerialDeviceIsIgnoredAndSelectionStaysAutomatic() {
        val serial = candidate(deviceId = 1)
        val keyboard = candidate(deviceId = 2, hasSerialPort = false)

        assertEquals(VpetUsbSelection.Selected(serial), select(listOf(serial, keyboard), preferredDeviceId = 2))
    }

    @Test
    fun ambiguousSelectionNeverPicksTheFirstDeviceSilently() {
        val first = candidate(deviceId = 1)
        val second = candidate(deviceId = 2)

        val selection = select(listOf(first, second))

        assertTrue("two adapters must require an explicit choice", selection is VpetUsbSelection.Ambiguous)
    }
}
