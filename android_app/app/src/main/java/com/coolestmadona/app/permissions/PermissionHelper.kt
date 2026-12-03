package com.coolestmadona.app.permissions

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.coolestmadona.app.BuildConfig

data class BondedDeviceSummary(
    val name: String,
    val address: String,
    val isTargetDongle: Boolean,
)

object PermissionHelper {

    const val TARGET_DONGLE_NAME = "Coolest_Madona_Dongle"
    private const val TAG = "PermissionHelper"

    /**
     * Returns the runtime Bluetooth permissions required for the given Android API level.
     * - API 31+ (Android 12+): BLUETOOTH_CONNECT and BLUETOOTH_SCAN (neverForLocation).
     * - API 26..30 (Android 8..11): ACCESS_FINE_LOCATION (BLUETOOTH / BLUETOOTH_ADMIN are install-time).
     */
    fun requiredBluetoothPermissions(sdkInt: Int = Build.VERSION.SDK_INT): List<String> {
        return if (sdkInt >= Build.VERSION_CODES.S) {
            listOf(
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_SCAN,
            )
        } else {
            listOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    fun missingBluetoothPermissions(
        context: Context,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): List<String> {
        return requiredBluetoothPermissions(sdkInt).filter { permission ->
            ContextCompat.checkSelfPermission(context, permission) != PackageManager.PERMISSION_GRANTED
        }
    }

    fun hasAllBluetoothPermissions(
        context: Context,
        sdkInt: Int = Build.VERSION.SDK_INT,
    ): Boolean = missingBluetoothPermissions(context, sdkInt).isEmpty()

    fun shouldShowRationaleForAny(
        activity: Activity?,
        permissions: List<String>,
    ): Boolean {
        if (activity == null) return false
        return permissions.any { permission ->
            ActivityCompat.shouldShowRequestPermissionRationale(activity, permission)
        }
    }

    fun getBluetoothAdapter(context: Context): BluetoothAdapter? {
        val manager = context.getSystemService(BluetoothManager::class.java)
        return manager?.adapter
    }

    fun isBluetoothSupported(context: Context): Boolean = getBluetoothAdapter(context) != null

    fun isBluetoothEnabled(context: Context): Boolean {
        val adapter = getBluetoothAdapter(context) ?: return false
        return try {
            adapter.isEnabled
        } catch (se: SecurityException) {
            logDebug("SecurityException checking Bluetooth enabled state: ${se.message}")
            false
        }
    }

    @SuppressLint("MissingPermission")
    fun getBondedClassicDevices(context: Context): List<BondedDeviceSummary> {
        if (!hasAllBluetoothPermissions(context)) return emptyList()
        val adapter = getBluetoothAdapter(context) ?: return emptyList()
        if (!isBluetoothEnabled(context)) return emptyList()

        return try {
            val bonded: Set<BluetoothDevice> = adapter.bondedDevices.orEmpty()
            bonded.map { device ->
                val cleanName = sanitizeDeviceName(device.name)
                val address = device.address.orEmpty()
                BondedDeviceSummary(
                    name = cleanName,
                    address = address,
                    isTargetDongle = cleanName.equals(TARGET_DONGLE_NAME, ignoreCase = false),
                )
            }.sortedWith(
                compareByDescending<BondedDeviceSummary> { it.isTargetDongle }
                    .thenBy { it.name.lowercase() }
            )
        } catch (se: SecurityException) {
            logDebug("SecurityException reading bonded devices: ${se.message}")
            emptyList()
        }
    }

    fun sanitizeDeviceName(rawName: String?): String {
        val cleaned = rawName
            .orEmpty()
            .replace("\r", "")
            .replace("\n", "")
            .trim()
        return cleaned.ifEmpty { "Unnamed Device" }
    }

    fun humanReadablePermissionLabel(permission: String): String = when (permission) {
        Manifest.permission.BLUETOOTH_CONNECT -> "Nearby Bluetooth Connect"
        Manifest.permission.BLUETOOTH_SCAN -> "Nearby Bluetooth Scan"
        Manifest.permission.ACCESS_FINE_LOCATION -> "Location (required by Android 11 and below for Bluetooth discovery)"
        else -> permission.substringAfterLast('.')
    }

    private fun logDebug(message: String) {
        if (BuildConfig.DEBUG) {
            Log.d(TAG, message)
        }
    }
}
