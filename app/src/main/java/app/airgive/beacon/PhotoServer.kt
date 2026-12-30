package app.airgive.beacon

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import app.airgive.data.EventLog
import java.util.concurrent.ConcurrentHashMap

/**
 * Côté receveur : sert par connexion la photo de profil et le profil complet.
 * Photo : pour tous les donneurs. Profil : pour les appareils Apple, qui ne lisent pas toujours le message étendu.
 * Le donneur s'abonne, puis le téléphone pousse la photo par paquets, sans attendre de demande
 * à chaque morceau : d'abord 4 octets (la taille totale), puis les données.
 */
@SuppressLint("MissingPermission")
class PhotoServer(private val context: Context, private val onClientGone: () -> Unit) {

    private var server: BluetoothGattServer? = null
    private var photoChar: BluetoothGattCharacteristic? = null
    private var photo = ByteArray(0)

    /** Profil complet (mêmes octets que le message étendu). Change à chaque don, sans rouvrir le service. */
    @Volatile
    var profile = ByteArray(0)

    /** Taille de paquet négociée par donneur, et position dans l'envoi (-1 = taille totale pas encore envoyée). */
    private val mtuOf = ConcurrentHashMap<String, Int>()
    private val posOf = ConcurrentHashMap<String, Int>()

    private val callback = object : BluetoothGattServerCallback() {
        override fun onConnectionStateChange(device: BluetoothDevice, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                mtuOf.remove(device.address)
                posOf.remove(device.address)
                onClientGone()
            }
        }

        // Lecture du profil, en plusieurs fois s'il dépasse un paquet : on répond à partir de [offset].
        override fun onCharacteristicReadRequest(
            device: BluetoothDevice, requestId: Int, offset: Int, characteristic: BluetoothGattCharacteristic,
        ) {
            val value = profile
            runCatching {
                when {
                    characteristic.uuid != PhotoShare.PROFILE ->
                        server?.sendResponse(device, requestId, BluetoothGatt.GATT_READ_NOT_PERMITTED, 0, null)
                    offset > value.size ->
                        server?.sendResponse(device, requestId, BluetoothGatt.GATT_INVALID_OFFSET, offset, null)
                    else -> {
                        if (offset == 0) EventLog.log(context, "Receveur : un appareil lit le profil par connexion (${value.size} octets)")
                        server?.sendResponse(
                            device, requestId, BluetoothGatt.GATT_SUCCESS, offset, value.copyOfRange(offset, value.size),
                        )
                    }
                }
            }
        }

        override fun onMtuChanged(device: BluetoothDevice, mtu: Int) {
            mtuOf[device.address] = mtu
        }

        // Le donneur annonce la taille de paquet qu'il a négociée (2 octets) : sur certains téléphones,
        // le receveur n'en est jamais informé autrement et enverrait des paquets de 20 octets.
        override fun onCharacteristicWriteRequest(
            device: BluetoothDevice, requestId: Int, characteristic: BluetoothGattCharacteristic,
            preparedWrite: Boolean, responseNeeded: Boolean, offset: Int, value: ByteArray?,
        ) {
            if (characteristic.uuid == PhotoShare.PHOTO && value != null && value.size >= 2) {
                val packet = ((value[0].toInt() and 0xFF) shl 8) or (value[1].toInt() and 0xFF)
                mtuOf[device.address] = packet.coerceIn(20, 509) + 3
            }
            if (responseNeeded) {
                runCatching { server?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, null) }
            }
        }

        override fun onDescriptorWriteRequest(
            device: BluetoothDevice, requestId: Int, descriptor: BluetoothGattDescriptor,
            preparedWrite: Boolean, responseNeeded: Boolean, offset: Int, value: ByteArray?,
        ) {
            if (responseNeeded) {
                runCatching { server?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, null) }
            }
            val subscribe = descriptor.uuid == PhotoShare.CCCD &&
                value != null && value.contentEquals(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
            if (subscribe) {
                EventLog.log(
                    context,
                    "Receveur : un donneur télécharge la photo (${photo.size} octets)",
                )
                posOf[device.address] = -1
                sendNext(device)
            }
        }

        override fun onDescriptorReadRequest(
            device: BluetoothDevice, requestId: Int, offset: Int, descriptor: BluetoothGattDescriptor,
        ) {
            runCatching {
                server?.sendResponse(
                    device, requestId, BluetoothGatt.GATT_SUCCESS, 0, BluetoothGattDescriptor.DISABLE_NOTIFICATION_VALUE,
                )
            }
        }

        override fun onNotificationSent(device: BluetoothDevice, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) sendNext(device) else posOf.remove(device.address)
        }
    }

    @Suppress("DEPRECATION")
    private fun sendNext(device: BluetoothDevice) {
        val ch = photoChar ?: return
        val pos = posOf[device.address] ?: return
        val size = photo.size
        val data = if (pos < 0) {
            byteArrayOf((size ushr 24).toByte(), (size ushr 16).toByte(), (size ushr 8).toByte(), size.toByte())
        } else {
            if (pos >= size) {
                posOf.remove(device.address)
                return
            }
            val packet = ((mtuOf[device.address] ?: 23) - 3).coerceIn(20, 509)
            photo.copyOfRange(pos, minOf(size, pos + packet))
        }
        posOf[device.address] = if (pos < 0) 0 else pos + data.size
        runCatching {
            ch.value = data
            if (server?.notifyCharacteristicChanged(device, ch, false) != true) posOf.remove(device.address)
        }.onFailure { posOf.remove(device.address) }
    }

    /**
     * Ouvre le service s'il ne l'est pas déjà, et retient la photo à servir (null = pas de photo).
     * Le service reste ouvert quand la photo ou le profil changent. Retourne false si le téléphone refuse.
     */
    fun ensure(bytes: ByteArray?): Boolean {
        val wanted = bytes ?: ByteArray(0)
        if (server != null) {
            if (!wanted.contentEquals(photo)) {
                // Nouvelle photo : les envois en cours de l'ancienne s'arrêtent, le donneur réessaiera.
                posOf.clear()
                photo = wanted
            }
            return true
        }
        photo = wanted
        return runCatching {
            val manager = context.getSystemService(BluetoothManager::class.java) ?: return false
            val opened = manager.openGattServer(context, callback) ?: return false
            val ch = BluetoothGattCharacteristic(
                PhotoShare.PHOTO,
                BluetoothGattCharacteristic.PROPERTY_NOTIFY or BluetoothGattCharacteristic.PROPERTY_WRITE,
                BluetoothGattCharacteristic.PERMISSION_WRITE,
            )
            ch.addDescriptor(
                BluetoothGattDescriptor(
                    PhotoShare.CCCD,
                    BluetoothGattDescriptor.PERMISSION_READ or BluetoothGattDescriptor.PERMISSION_WRITE,
                ),
            )
            val profileChar = BluetoothGattCharacteristic(
                PhotoShare.PROFILE,
                BluetoothGattCharacteristic.PROPERTY_READ,
                BluetoothGattCharacteristic.PERMISSION_READ,
            )
            val service = BluetoothGattService(PhotoShare.SERVICE, BluetoothGattService.SERVICE_TYPE_PRIMARY)
            service.addCharacteristic(ch)
            service.addCharacteristic(profileChar)
            opened.addService(service)
            photoChar = ch
            server = opened
            true
        }.getOrElse {
            EventLog.log(context, "Receveur : service Bluetooth (photo et profil) refusé : ${it.javaClass.simpleName} ${it.message}")
            false
        }
    }

    fun stop() {
        runCatching { server?.close() }
        server = null
        photoChar = null
        mtuOf.clear()
        posOf.clear()
    }
}
