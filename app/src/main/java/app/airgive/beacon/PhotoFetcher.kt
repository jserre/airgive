package app.airgive.beacon

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import app.airgive.data.EventLog
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Côté donneur : télécharge la photo d'un receveur par une courte connexion Bluetooth,
 * une seule à la fois, puis la garde sur le téléphone.
 * Le donneur s'abonne et le receveur pousse la photo par paquets (4 octets de taille, puis les données).
 */
@SuppressLint("MissingPermission")
object PhotoFetcher {
    private val handler = Handler(Looper.getMainLooper())
    private var busyKey: String? = null
    private var current: BluetoothGatt? = null
    private val retryAfter = HashMap<String, Long>()
    private const val TIMEOUT_MS = 20_000L
    private const val CONNECT_TIMEOUT_MS = 8_000L
    /**
     * Attente avant un nouvel essai, comptée à partir de la fin de l'essai raté : courte d'abord, puis plus longue.
     * Pas d'essai immédiat : chaque essai met la recherche Bluetooth en pause puis la relance, et Android bloque
     * une app qui relance sa recherche plus de 5 fois en 30 s. Une connexion qui vient d'échouer (erreur 133)
     * a aussi besoin d'un court répit avant de réussir.
     */
    private val RETRY_DELAYS_MS = longArrayOf(2_000L, 5_000L, 10_000L, 30_000L)
    private val failures = HashMap<String, Int>()

    /** Prévenu au début (true) et à la fin (false) d'un téléchargement : la recherche se met en pause pendant ce temps. */
    var onBusy: ((Boolean) -> Unit)? = null
    private const val MAX_BYTES = 60_000

    fun cached(context: Context, id: String, tag: String): File? =
        PhotoShare.cacheFile(context, id, tag).takeIf { it.exists() && it.length() > 0 }?.also { PhotoShare.markSeen(it) }

    /** À appeler depuis le fil principal. Ne fait rien si un téléchargement est en cours ou vient d'échouer. */
    fun maybeFetch(context: Context, device: BluetoothDevice, id: String, tag: String, name: String) {
        val app = context.applicationContext
        if (busyKey != null || !PhotoShare.hasConnect(app)) return
        val key = "$id/$tag"
        val startedAt = SystemClock.elapsedRealtime()
        if ((retryAfter[key] ?: 0L) > startedAt) return
        busyKey = key

        val buffer = ByteArrayOutputStream()
        var expected = -1
        var mtuSeen = 23
        var connected = false
        // Durée de chaque étape, pour savoir où le temps passe.
        val steps = StringBuilder()
        fun mark(step: String) {
            steps.append(" · ").append(step).append(" +").append(SystemClock.elapsedRealtime() - startedAt).append(" ms")
        }

        fun finish(gatt: BluetoothGatt?, bytes: ByteArray?, problem: String?) = handler.post {
            if (busyKey != key) return@post
            busyKey = null
            handler.removeCallbacksAndMessages(key)
            val ms = SystemClock.elapsedRealtime() - startedAt
            val ok = bytes != null && bytes.isNotEmpty() && BitmapFactory.decodeByteArray(bytes, 0, bytes.size) != null
            if (ok) {
                failures.remove(key)
                retryAfter.remove(key)
            } else {
                val n = failures[key] ?: 0
                failures[key] = n + 1
                retryAfter[key] = SystemClock.elapsedRealtime() + RETRY_DELAYS_MS[minOf(n, RETRY_DELAYS_MS.size - 1)]
            }
            if (ok && bytes != null) {
                // Une seule photo gardée par receveur.
                PhotoShare.cacheFile(app, id, tag).parentFile?.listFiles()
                    ?.filter { it.name.startsWith(id + "_") }?.forEach { it.delete() }
                PhotoShare.cacheFile(app, id, tag).writeBytes(bytes)
                EventLog.log(app, "Donneur : photo de « $name » reçue (${bytes.size} octets en $ms ms, paquets de ${mtuSeen - 3})$steps")
            } else {
                EventLog.log(
                    app,
                    "Donneur : photo de « $name » non reçue après $ms ms (${problem ?: "image illisible"}, ${buffer.size()} octets reçus)$steps",
                )
            }
            runCatching { (gatt ?: current)?.disconnect() }
            runCatching { (gatt ?: current)?.close() }
            current = null
            onBusy?.invoke(false)
        }

        fun packet(gatt: BluetoothGatt, value: ByteArray) {
            var from = 0
            if (expected < 0) {
                if (value.size < 4) return
                expected = ((value[0].toInt() and 0xFF) shl 24) or ((value[1].toInt() and 0xFF) shl 16) or
                    ((value[2].toInt() and 0xFF) shl 8) or (value[3].toInt() and 0xFF)
                mark("premier paquet")
                if (expected <= 0 || expected > MAX_BYTES) {
                    finish(gatt, null, "taille annoncée invalide ($expected)"); return
                }
                from = 4
            }
            buffer.write(value, from, value.size - from)
            if (buffer.size() >= expected) finish(gatt, buffer.toByteArray(), null)
        }

        @Suppress("DEPRECATION")
        fun subscribe(gatt: BluetoothGatt, ch: BluetoothGattCharacteristic) {
            val cccd = ch.getDescriptor(PhotoShare.CCCD)
            if (cccd == null) {
                finish(gatt, null, "abonnement impossible"); return
            }
            cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            if (!gatt.writeDescriptor(cccd)) finish(gatt, null, "abonnement refusé")
        }

        val callback = object : BluetoothGattCallback() {
            // Ordre choisi pour afficher au plus vite : on s'abonne d'abord (la photo commence à arriver
            // par petits paquets), puis on négocie de gros paquets pendant que le transfert tourne déjà.
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    connected = true
                    mark("connecté")
                    gatt.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH)
                    if (!gatt.discoverServices()) finish(gatt, null, "recherche du service refusée")
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    finish(gatt, null, "connexion coupée, statut $status")
                }
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                val ch = gatt.getService(PhotoShare.SERVICE)?.getCharacteristic(PhotoShare.PHOTO)
                mark("service trouvé")
                if (ch == null) {
                    finish(gatt, null, "service photo absent"); return
                }
                gatt.setCharacteristicNotification(ch, true)
                subscribe(gatt, ch)
            }

            override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    finish(gatt, null, "abonnement en échec, statut $status"); return
                }
                mark("abonné")
                gatt.requestMtu(517)
            }

            @Suppress("DEPRECATION")
            override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
                if (status != BluetoothGatt.GATT_SUCCESS) return
                mtuSeen = mtu
                mark("gros paquets négociés")
                // On annonce notre taille de paquet au receveur : la suite de la photo arrive par gros paquets.
                val ch = gatt.getService(PhotoShare.SERVICE)?.getCharacteristic(PhotoShare.PHOTO) ?: return
                val packet = (mtu - 3).coerceIn(20, 509)
                ch.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                ch.value = byteArrayOf((packet ushr 8).toByte(), packet.toByte())
                gatt.writeCharacteristic(ch)
            }

            override fun onCharacteristicWrite(gatt: BluetoothGatt, ch: BluetoothGattCharacteristic, status: Int) {
                mark("gros paquets actifs, ${buffer.size()} octets déjà reçus")
            }

            // Android 13 et plus.
            override fun onCharacteristicChanged(
                gatt: BluetoothGatt, ch: BluetoothGattCharacteristic, value: ByteArray,
            ) = packet(gatt, value)

            // Android 12 et moins.
            @Deprecated("Ancienne forme, encore appelée avant Android 13")
            @Suppress("DEPRECATION")
            override fun onCharacteristicChanged(gatt: BluetoothGatt, ch: BluetoothGattCharacteristic) =
                packet(gatt, ch.value ?: ByteArray(0))
        }

        try {
            // La recherche Bluetooth est mise en pause : sur certains téléphones elle retarde la connexion.
            onBusy?.invoke(true)
            current = device.connectGatt(
                app, false, callback, BluetoothDevice.TRANSPORT_LE, BluetoothDevice.PHY_LE_1M_MASK,
            )
            handler.postAtTime(
                { if (!connected) finish(current, null, "pas de connexion en 8 s") },
                key, SystemClock.uptimeMillis() + CONNECT_TIMEOUT_MS,
            )
            handler.postAtTime({ finish(current, null, "délai dépassé") }, key, SystemClock.uptimeMillis() + TIMEOUT_MS)
        } catch (e: Exception) {
            finish(null, null, "${e.javaClass.simpleName} ${e.message}")
        }
    }
}
