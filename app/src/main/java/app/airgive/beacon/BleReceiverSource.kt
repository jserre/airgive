package app.airgive.beacon

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import app.airgive.R
import app.airgive.data.EventLog
import app.airgive.data.NearbyReceiver
import app.airgive.data.Proximity
import app.airgive.data.ReceiverSource

/**
 * Balayage Bluetooth côté donneur, uniquement quand l'app est ouverte.
 * Les receveurs sont triés par force du signal et disparaissent après 15 s sans signal.
 */
class BleReceiverSource(private val context: Context) : ReceiverSource {

    private class Seen(var receiver: NearbyReceiver, var rssi: Double, var lastSeen: Long)

    private val handler = Handler(Looper.getMainLooper())
    private val seen = LinkedHashMap<String, Seen>()
    private var onUpdate: (List<NearbyReceiver>) -> Unit = {}
    private var onProblem: (Int?) -> Unit = {}
    private var scanning = false

    private var scanStartedAt = 0L

    private val tick = object : Runnable {
        override fun run() {
            publish()
            // Android bride les recherches longues : on relance toutes les 2 minutes.
            if (scanning && !paused && SystemClock.elapsedRealtime() - scanStartedAt > RESTART_MS) restartScan()
            handler.postDelayed(this, 1000)
        }
    }

    private val callback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) = handle(result)
        override fun onBatchScanResults(results: MutableList<ScanResult>) = results.forEach { handle(it) }
        override fun onScanFailed(errorCode: Int) {
            EventLog.log(context, "Donneur : recherche en ÉCHEC, code $errorCode")
            scanning = false
            onProblem(if (errorCode == SCAN_FAILED_APPLICATION_REGISTRATION_FAILED) R.string.scan_too_often else R.string.scan_failed)
        }
    }

    fun hasPermission(): Boolean = requiredPermissions(context).isEmpty()

    @SuppressLint("MissingPermission")
    override fun start(onUpdate: (List<NearbyReceiver>) -> Unit, onProblem: (Int?) -> Unit) {
        this.onUpdate = onUpdate
        this.onProblem = onProblem
        onUpdate(emptyList())
        if (!hasPermission()) {
            onProblem(R.string.scan_need_permission); return
        }
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
        if (adapter == null) {
            onProblem(R.string.ble_no_ble); return
        }
        if (!adapter.isEnabled) {
            onProblem(R.string.scan_bt_off); return
        }
        val scanner = adapter.bluetoothLeScanner ?: run { onProblem(R.string.scan_bt_off); return }
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .apply {
                if (adapter.isLeExtendedAdvertisingSupported) {
                    setLegacy(false)
                    setPhy(ScanSettings.PHY_LE_ALL_SUPPORTED)
                }
            }
            .build()
        try {
            scanner.startScan(null, settings, callback)
            scanning = true
            scanStartedAt = SystemClock.elapsedRealtime()
            lastSettings = settings
            PhotoFetcher.onBusy = { busy -> if (busy) pauseForPhoto() else resumeAfterPhoto() }
            EventLog.log(context, "Donneur : recherche démarrée (étendue=${adapter.isLeExtendedAdvertisingSupported}), batterie ${EventLog.battery(context)}")
            onProblem(if (adapter.isLeExtendedAdvertisingSupported) null else R.string.scan_no_extended)
            handler.post(tick)
        } catch (e: SecurityException) {
            onProblem(R.string.scan_need_permission)
        }
    }

    /** Recherche suspendue le temps de télécharger une photo (quelques secondes). */
    private var paused = false

    @SuppressLint("MissingPermission")
    private fun pauseForPhoto() {
        if (!scanning || paused) return
        paused = true
        runCatching {
            context.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeScanner?.stopScan(callback)
        }
    }

    private fun resumeAfterPhoto() {
        if (!paused) return
        paused = false
        if (!scanning) return
        // Personne n'a pu être entendu pendant la pause : on ne compte pas ce temps comme une absence.
        val now = SystemClock.elapsedRealtime()
        seen.values.forEach { it.lastSeen = now }
        restartScan()
    }

    private var lastSettings: ScanSettings? = null
    private var resultsSinceRestart = 0

    @SuppressLint("MissingPermission")
    private fun restartScan() {
        val scanner = context.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeScanner ?: return
        val settings = lastSettings ?: return
        try {
            scanner.stopScan(callback)
            scanner.startScan(null, settings, callback)
            scanStartedAt = SystemClock.elapsedRealtime()
            EventLog.log(context, "Donneur : recherche relancée (2 min), ${seen.size} receveur(s) visibles, résultats reçus depuis : $resultsSinceRestart")
            resultsSinceRestart = 0
        } catch (e: SecurityException) {
            onProblem(R.string.scan_need_permission)
        }
    }

    @SuppressLint("MissingPermission")
    override fun stop() {
        if (scanning) EventLog.log(context, "Donneur : recherche arrêtée (app quittée ou rafraîchie)")
        PhotoFetcher.onBusy = null
        paused = false
        handler.removeCallbacks(tick)
        if (scanning) {
            runCatching {
                context.getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeScanner?.stopScan(callback)
            }
        }
        scanning = false
        seen.clear()
    }

    private fun handle(result: ScanResult) {
        val decoded = BeaconPayload.decode(result.scanRecord?.getManufacturerSpecificData(BeaconPayload.COMPANY_ID))
            ?: return
        resultsSinceRestart++
        val now = SystemClock.elapsedRealtime()
        val s = seen[decoded.id]
        if (s == null) EventLog.log(context, "Donneur : receveur « ${decoded.name} » détecté, signal ${result.rssi} dBm")
        // Lissage du signal pour éviter que la liste saute à chaque mesure.
        val rssi = if (s == null) result.rssi.toDouble() else s.rssi * 0.7 + result.rssi * 0.3
        // Photo : déjà téléchargée, ou à télécharger par une courte connexion.
        val photo = if (decoded.photoTag.isBlank()) null else PhotoFetcher.cached(context, decoded.id, decoded.photoTag)
        if (decoded.photoTag.isNotBlank() && photo == null && result.isConnectable) {
            PhotoFetcher.maybeFetch(context, result.device, decoded.id, decoded.photoTag, decoded.name)
        }
        val receiver = NearbyReceiver(
            id = decoded.id,
            name = decoded.name.ifBlank { "?" },
            proximity = proximityOf(rssi),
            thanks = decoded.thanks,
            lydiaLink = decoded.link,
            // Même calcul que sur le téléphone du receveur (MainActivity) : même avatar dessiné des deux côtés.
            avatarSeed = decoded.id.hashCode(),
            rssi = rssi.toInt(),
            donationSeq = decoded.donationSeq,
            lastDonationCents = decoded.lastDonationCents,
            confirms = decoded.confirms,
            photoPath = photo?.path,
            // Pas d'indicateur de chargement si la photo ne peut pas être téléchargée.
            photoExpected = decoded.photoTag.isNotBlank() && result.isConnectable && PhotoShare.hasConnect(context),
            photoTag = decoded.photoTag,
            listed = !decoded.unlisted,
        )
        if (s == null) seen[decoded.id] = Seen(receiver, rssi, now) else {
            s.receiver = receiver; s.rssi = rssi; s.lastSeen = now
        }
    }

    private fun publish() {
        val now = SystemClock.elapsedRealtime()
        if (!paused) seen.entries.removeAll {
            val lost = now - it.value.lastSeen > TIMEOUT_MS
            if (lost) EventLog.log(context, "Donneur : receveur « ${it.value.receiver.name} » perdu (15 s sans signal, dernier ${it.value.rssi.toInt()} dBm)")
            lost
        }
        onUpdate(seen.values.sortedByDescending { it.rssi }.map { it.receiver })
    }

    companion object {
        private const val TIMEOUT_MS = 15_000L
        private const val RESTART_MS = 120_000L

        /** Seuils : 3 m (environ -57 dBm) et 10 m (environ -70 dBm) avec le modèle ci-dessous. Indicatifs, à ajuster après les essais. */
        fun proximityOf(rssi: Double): Proximity {
            val m = approxMeters(rssi.toInt())
            return when {
                m < 3 -> Proximity.VERY_CLOSE
                m < 10 -> Proximity.CLOSE
                else -> Proximity.FAR
            }
        }

        /**
         * Distance approximative à partir du signal (modèle de propagation simple).
         * Très imprécis : corps, poche, murs peuvent doubler ou tripler l'écart.
         * RSSI_AT_1M et PATH_LOSS sont à recalibrer avec les mesures à 1, 5 et 15 m.
         */
        const val RSSI_AT_1M = -45.0
        const val PATH_LOSS = 2.5

        fun approxMeters(rssi: Int): Double = Math.pow(10.0, (RSSI_AT_1M - rssi) / (10 * PATH_LOSS))

        fun requiredPermissions(context: Context): List<String> {
            val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                listOf(Manifest.permission.BLUETOOTH_SCAN)
            } else {
                listOf(Manifest.permission.ACCESS_FINE_LOCATION)
            }
            return perms.filter { context.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        }
    }
}
