package app.airgive.beacon

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

object BeaconPermissions {
    /** Autorisations manquantes pour être visible (émettre + afficher la notification permanente). */
    fun missingForAdvertising(context: Context): List<String> {
        val perms = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            perms += Manifest.permission.BLUETOOTH_ADVERTISE
            // Même groupe « Appareils à proximité » : sert à envoyer la photo aux donneurs.
            perms += Manifest.permission.BLUETOOTH_CONNECT
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) perms += Manifest.permission.POST_NOTIFICATIONS
        return perms.filter { context.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
    }

    fun canAdvertise(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_ADVERTISE) == PackageManager.PERMISSION_GRANTED
}
