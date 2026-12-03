package com.coolestmadona.app.permissions

import android.Manifest
import org.junit.Assert.assertEquals
import org.junit.Test

class PermissionHelperTest {

    @Test
    fun requiredBluetoothPermissions_api31AndAbove_usesNearbyDevicesOnly() {
        val api31 = PermissionHelper.requiredBluetoothPermissions(sdkInt = 31)
        val api34 = PermissionHelper.requiredBluetoothPermissions(sdkInt = 34)

        val expected = listOf(
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.BLUETOOTH_SCAN,
        )
        assertEquals(expected, api31)
        assertEquals(expected, api34)
    }

    @Test
    fun requiredBluetoothPermissions_api30AndBelow_usesFineLocation() {
        val api26 = PermissionHelper.requiredBluetoothPermissions(sdkInt = 26)
        val api30 = PermissionHelper.requiredBluetoothPermissions(sdkInt = 30)

        val expected = listOf(Manifest.permission.ACCESS_FINE_LOCATION)
        assertEquals(expected, api26)
        assertEquals(expected, api30)
    }

    @Test
    fun sanitizeDeviceName_stripsControlCharsAndHandlesBlank() {
        assertEquals("Coolest_Madona_Dongle", PermissionHelper.sanitizeDeviceName("  Coolest_Madona_Dongle\r\n "))
        assertEquals("Unnamed Device", PermissionHelper.sanitizeDeviceName("\r\n   "))
        assertEquals("Unnamed Device", PermissionHelper.sanitizeDeviceName(null))
    }
}
