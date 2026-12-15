package app.airgive.data

import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import app.airgive.R

/**
 * Le téléphone sait-il émettre en Bluetooth Low Energy (mode « annonceur ») ?
 * Certains modèles d'entrée de gamme ne le peuvent pas. Ne demande aucune autorisation
 * sur Android 12 et plus.
 */
object BleCheck {
    @Suppress("MissingPermission")
    fun advertisingStatus(context: Context): Int {
        if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)) {
            return R.string.ble_no_ble
        }
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
            ?: return R.string.ble_no_ble
        return runCatching {
            when {
                !adapter.isEnabled -> R.string.ble_off
                adapter.isMultipleAdvertisementSupported && adapter.isLeExtendedAdvertisingSupported -> R.string.ble_ok
                adapter.isMultipleAdvertisementSupported -> R.string.ble_ok_legacy
                else -> R.string.ble_cannot_advertise
            }
        }.getOrDefault(R.string.ble_unknown)
    }
}
