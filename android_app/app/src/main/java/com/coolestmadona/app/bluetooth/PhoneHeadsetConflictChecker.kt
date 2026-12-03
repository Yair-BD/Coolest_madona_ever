package com.coolestmadona.app.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.util.Log
import com.coolestmadona.app.BuildConfig
import com.coolestmadona.app.permissions.BondedDeviceSummary
import com.coolestmadona.app.permissions.PermissionHelper
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

data class PhoneHeadsetConflict(
    val hasActiveAudioProfile: Boolean = false,
    val connectedDevices: List<BondedDeviceSummary> = emptyList(),
) {
    fun matchesMac(macAddress: String): Boolean {
        return connectedDevices.any { it.address.equals(macAddress, ignoreCase = true) }
    }
}

/**
 * Checks whether the Android phone itself is currently connected to a Classic Bluetooth
 * headset (HEADSET / A2DP profile), which commonly blocks the dongle from pairing with
 * that same headset.
 */
class PhoneHeadsetConflictChecker(
    context: Context,
) {
    private val appContext: Context = context.applicationContext

    @SuppressLint("MissingPermission")
    suspend fun checkConflicts(): PhoneHeadsetConflict {
        if (!PermissionHelper.hasAllBluetoothPermissions(appContext)) {
            return PhoneHeadsetConflict()
        }
        val adapter = PermissionHelper.getBluetoothAdapter(appContext)
            ?: return PhoneHeadsetConflict()
        if (!PermissionHelper.isBluetoothEnabled(appContext)) {
            return PhoneHeadsetConflict()
        }

        val headsetActive = isProfileActive(adapter, BluetoothProfile.HEADSET)
        val a2dpActive = isProfileActive(adapter, BluetoothProfile.A2DP)
        val hasActive = headsetActive || a2dpActive

        if (!hasActive) {
            return PhoneHeadsetConflict(hasActiveAudioProfile = false, connectedDevices = emptyList())
        }

        val devicesByMac = linkedMapOf<String, BondedDeviceSummary>()
        if (headsetActive) {
            queryConnectedDevicesForProfile(adapter, BluetoothProfile.HEADSET)
                .forEach { devicesByMac[it.address.uppercase()] = it }
        }
        if (a2dpActive) {
            queryConnectedDevicesForProfile(adapter, BluetoothProfile.A2DP)
                .forEach { devicesByMac[it.address.uppercase()] = it }
        }

        return PhoneHeadsetConflict(
            hasActiveAudioProfile = true,
            connectedDevices = devicesByMac.values.toList(),
        )
    }

    @SuppressLint("MissingPermission")
    private fun isProfileActive(
        adapter: android.bluetooth.BluetoothAdapter,
        profile: Int,
    ): Boolean {
        return try {
            val state = adapter.getProfileConnectionState(profile)
            state == BluetoothProfile.STATE_CONNECTED || state == BluetoothProfile.STATE_CONNECTING
        } catch (se: SecurityException) {
            logDebug("SecurityException querying BT profile $profile: ${se.message}")
            false
        } catch (e: Exception) {
            logDebug("Error querying BT profile $profile: ${e.message}")
            false
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun queryConnectedDevicesForProfile(
        adapter: android.bluetooth.BluetoothAdapter,
        profile: Int,
    ): List<BondedDeviceSummary> {
        return withTimeoutOrNull(PROFILE_PROXY_TIMEOUT_MS) {
            suspendCancellableCoroutine { continuation ->
                val listener = object : BluetoothProfile.ServiceListener {
                    override fun onServiceConnected(profileId: Int, proxy: BluetoothProfile) {
                        val devices = try {
                            proxy.connectedDevices.orEmpty().map { device ->
                                BondedDeviceSummary(
                                    name = PermissionHelper.sanitizeDeviceName(device.name),
                                    address = device.address.orEmpty().uppercase(),
                                    isTargetDongle = false,
                                )
                            }
                        } catch (se: SecurityException) {
                            logDebug("SecurityException reading profile devices: ${se.message}")
                            emptyList()
                        } finally {
                            runCatching { adapter.closeProfileProxy(profileId, proxy) }
                        }
                        if (continuation.isActive) {
                            continuation.resume(devices)
                        }
                    }

                    override fun onServiceDisconnected(profileId: Int) {
                        // Nothing to clean up; proxy already closed or disconnected.
                    }
                }

                val bound = try {
                    adapter.getProfileProxy(appContext, listener, profile)
                } catch (se: SecurityException) {
                    logDebug("SecurityException binding profile proxy $profile: ${se.message}")
                    false
                } catch (e: Exception) {
                    logDebug("Error binding profile proxy $profile: ${e.message}")
                    false
                }

                if (!bound && continuation.isActive) {
                    continuation.resume(emptyList())
                }
            }
        }.orEmpty()
    }

    private fun logDebug(message: String) {
        if (BuildConfig.DEBUG) {
            Log.d(TAG, message)
        }
    }

    companion object {
        private const val TAG = "HeadsetConflictChecker"
        private const val PROFILE_PROXY_TIMEOUT_MS = 1_500L
    }
}
