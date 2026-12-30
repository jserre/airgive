package app.airgive.beacon

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertisingSet
import android.bluetooth.le.AdvertisingSetCallback
import android.bluetooth.le.AdvertisingSetParameters
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.airgive.MainActivity
import app.airgive.R
import app.airgive.data.EventLog
import app.airgive.data.Store
import android.os.Handler
import android.os.Looper

/**
 * Service au premier plan (type « appareil connecté ») qui émet le profil du receveur en Bluetooth,
 * y compris écran éteint. Une notification permanente l'accompagne, avec un bouton « Devenir invisible ».
 */
class ReceiverBeaconService : Service() {

    private var advertisingCallback: AdvertisingSetCallback? = null
    /** Second message, classique : le « signal court » pour les appareils Apple (docs/signal-court.md). */
    private var shortCallback: AdvertisingSetCallback? = null
    private var btReceiverRegistered = false
    private val handler = Handler(Looper.getMainLooper())

    /** Après le passage d'un donneur venu chercher la photo, certains téléphones cessent de diffuser : on relance. */
    private val readvertise = Runnable {
        if (Store(this).visible && BeaconStatus.state != BeaconStatus.State.PROBLEM) {
            stopAdvertising()
            startAdvertising()
        }
    }
    private val photoServer by lazy {
        PhotoServer(this) {
            handler.removeCallbacks(readvertise)
            handler.postDelayed(readvertise, 1500L)
        }
    }

    /** Battement toutes les 5 minutes : prouve que le service tourne encore, avec la batterie. */
    private val heartbeat = object : Runnable {
        override fun run() {
            EventLog.log(this@ReceiverBeaconService,
                "Receveur : toujours actif, diffusion=${advertisingCallback != null}, état=${BeaconStatus.state}, batterie ${EventLog.battery(this@ReceiverBeaconService)}")
            handler.postDelayed(this, 5 * 60_000L)
        }
    }

    private val btStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, -1)) {
                BluetoothAdapter.STATE_ON -> {
                    EventLog.log(context, "Receveur : Bluetooth rallumé, relance de la diffusion")
                    updateNotification(btOff = false)
                    startAdvertising()
                }
                BluetoothAdapter.STATE_TURNING_OFF, BluetoothAdapter.STATE_OFF -> {
                    val avion = android.provider.Settings.Global.getInt(context.contentResolver, android.provider.Settings.Global.AIRPLANE_MODE_ON, 0) == 1
                    EventLog.log(context, "Receveur : Bluetooth éteint (mode avion=$avion, batterie ${EventLog.battery(context)})")
                    stopAdvertising()
                    // Bluetooth coupé : le service par connexion n'existe plus, il sera rouvert au retour.
                    photoServer.stop()
                    BeaconStatus.set(BeaconStatus.State.PROBLEM, R.string.beacon_bt_off)
                    updateNotification(btOff = true)
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) EventLog.log(this, "Receveur : service relancé par le système après un arrêt (START_STICKY)")
        when (intent?.action) {
            ACTION_STOP -> {
                EventLog.log(this, "Receveur : devient invisible (bouton)")
                Store(this).visible = false
                shutdown()
                return START_NOT_STICKY
            }
            ACTION_REFRESH -> {
                stopAdvertising()
                // Petit délai : certains téléphones refusent de relancer la diffusion dans la foulée.
                handler.postDelayed({ if (advertisingCallback == null && Store(this).visible) startAdvertising() }, 400L)
                return START_STICKY
            }
        }
        try {
            ServiceCompat.startForeground(
                this, NOTIFICATION_ID, buildNotification(),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE else 0,
            )
        } catch (e: Exception) {
            EventLog.log(this, "Receveur : ÉCHEC démarrage au premier plan : ${e.javaClass.simpleName} ${e.message}")
            BeaconStatus.set(BeaconStatus.State.PROBLEM, R.string.beacon_cannot_start)
            stopSelf()
            return START_NOT_STICKY
        }
        if (!btReceiverRegistered) {
            ContextCompat.registerReceiver(
                this, btStateReceiver, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            btReceiverRegistered = true
        }
        if (advertisingCallback == null) {
            EventLog.log(this, "Receveur : service démarré, batterie ${EventLog.battery(this)}")
            startAdvertising()
            handler.removeCallbacks(heartbeat)
            handler.postDelayed(heartbeat, 5 * 60_000L)
        }
        return START_STICKY
    }

    @SuppressLint("MissingPermission")
    private fun startAdvertising() {
        val adapter = getSystemService(BluetoothManager::class.java)?.adapter
        if (adapter == null) {
            BeaconStatus.set(BeaconStatus.State.PROBLEM, R.string.ble_no_ble); return
        }
        if (!adapter.isEnabled) {
            BeaconStatus.set(BeaconStatus.State.PROBLEM, R.string.beacon_bt_off)
            updateNotification(btOff = true)
            return
        }
        val advertiser = adapter.bluetoothLeAdvertiser
        if (advertiser == null) {
            BeaconStatus.set(BeaconStatus.State.PROBLEM, R.string.ble_cannot_advertise); return
        }
        val store = Store(this)
        val extended = adapter.isLeExtendedAdvertisingSupported
        // Étendu : on reste sous ~190 octets pour tenir dans un seul paquet radio (pas d'enchaînement).
        val maxPayload = if (extended) minOf(adapter.leMaximumAdvertisingDataLength, 191) - 4 else 24
        // Photo : seulement en diffusion étendue, si une photo existe et si le téléphone accepte de la servir.
        if (extended && !PhotoShare.hasConnect(this)) {
            EventLog.log(this, "Receveur : photo non partagée (autorisation « Appareils à proximité » manquante)")
        }
        // Le service par connexion reste ouvert tant qu'on est visible, même sans photo : il sert aussi le profil.
        val wantsServer = extended && PhotoShare.hasConnect(this)
        val thumb = if (wantsServer) PhotoShare.thumb(this) else null
        val serverOpen = wantsServer && photoServer.ensure(thumb)
        if (!serverOpen) photoServer.stop()
        val servesPhoto = thumb != null && serverOpen
        val payload = BeaconPayload.encode(
            store.receiverId, store.profileLink, store.profileName, store.profileThanks, maxPayload,
            donationSeq = store.donationSeq, lastDonationCents = store.lastDonationCents,
            confirms = app.airgive.lydia.LydiaNotifications.accessGranted(this),
            photoTag = if (servesPhoto && thumb != null) PhotoShare.tag(thumb) else "",
            unlisted = !store.listedInCrossed,
        )
        photoServer.profile = payload
        val params = AdvertisingSetParameters.Builder()
            .setLegacyMode(!extended)
            .setConnectable(servesPhoto)
            .setScannable(false)
            .setInterval(AdvertisingSetParameters.INTERVAL_MEDIUM)
            .setTxPowerLevel(AdvertisingSetParameters.TX_POWER_HIGH)
            .apply {
                if (extended) {
                    setPrimaryPhy(BluetoothDevice.PHY_LE_1M)
                    setSecondaryPhy(BluetoothDevice.PHY_LE_1M)
                }
            }
            .build()
        val data = AdvertiseData.Builder()
            .setIncludeDeviceName(false)
            .setIncludeTxPowerLevel(false)
            .addManufacturerData(BeaconPayload.COMPANY_ID, payload)
            .build()
        val callback = object : AdvertisingSetCallback() {
            override fun onAdvertisingSetStarted(set: AdvertisingSet?, txPower: Int, status: Int) {
                EventLog.log(this@ReceiverBeaconService,
                    "Receveur : diffusion ${if (status == ADVERTISE_SUCCESS) "démarrée" else "ÉCHEC code $status"} (étendue=$extended, photo=$servesPhoto, ${payload.size} octets, puissance $txPower dBm)")
                if (status == ADVERTISE_SUCCESS) {
                    BeaconStatus.set(
                        BeaconStatus.State.ON,
                        if (extended) R.string.beacon_on_extended else R.string.beacon_on_legacy,
                    )
                } else {
                    advertisingCallback = null
                    BeaconStatus.set(BeaconStatus.State.PROBLEM, R.string.beacon_failed)
                }
            }
        }
        BeaconStatus.set(BeaconStatus.State.STARTING, R.string.beacon_starting)
        try {
            advertiser.startAdvertisingSet(params, data, null, null, null, callback)
            advertisingCallback = callback
            if (serverOpen) startShortSignal(advertiser, payload)
        } catch (e: SecurityException) {
            EventLog.log(this, "Receveur : autorisation Bluetooth manquante")
            BeaconStatus.set(BeaconStatus.State.PROBLEM, R.string.beacon_need_permission)
        } catch (e: IllegalArgumentException) {
            EventLog.log(this, "Receveur : paramètres refusés : ${e.message}")
            BeaconStatus.set(BeaconStatus.State.PROBLEM, R.string.beacon_failed)
        }
    }

    /**
     * Signal court : message classique de 7 octets (« AG », version 2, empreinte du profil), connectable.
     * Un appareil qui ne lit pas le message étendu le voit, se connecte et lit le profil.
     * Android impose qu'un message classique connectable réponde aussi aux demandes d'information (« scannable »).
     * En cas de refus du téléphone, on le note et on continue : le message étendu n'en souffre pas.
     */
    @SuppressLint("MissingPermission")
    private fun startShortSignal(advertiser: android.bluetooth.le.BluetoothLeAdvertiser, profile: ByteArray) {
        val short = BeaconPayload.encodeShort(profile)
        val callback = object : AdvertisingSetCallback() {
            override fun onAdvertisingSetStarted(set: AdvertisingSet?, txPower: Int, status: Int) {
                EventLog.log(this@ReceiverBeaconService,
                    "Receveur : signal court ${if (status == ADVERTISE_SUCCESS) "démarré" else "ÉCHEC code $status"} (empreinte ${short.drop(3).joinToString("") { "%02x".format(it) }})")
                if (status != ADVERTISE_SUCCESS && shortCallback === this) shortCallback = null
            }
        }
        try {
            val params = AdvertisingSetParameters.Builder()
                .setLegacyMode(true)
                .setConnectable(true)
                .setScannable(true)
                .setInterval(AdvertisingSetParameters.INTERVAL_MEDIUM)
                .setTxPowerLevel(AdvertisingSetParameters.TX_POWER_HIGH)
                .build()
            val data = AdvertiseData.Builder()
                .setIncludeDeviceName(false)
                .setIncludeTxPowerLevel(false)
                .addManufacturerData(BeaconPayload.COMPANY_ID, short)
                .build()
            advertiser.startAdvertisingSet(params, data, null, null, null, callback)
            shortCallback = callback
        } catch (e: Exception) {
            EventLog.log(this, "Receveur : signal court refusé : ${e.javaClass.simpleName} ${e.message}")
        }
    }

    @SuppressLint("MissingPermission")
    private fun stopAdvertising() {
        val advertiser = getSystemService(BluetoothManager::class.java)?.adapter?.bluetoothLeAdvertiser
        shortCallback?.let { cb -> runCatching { advertiser?.stopAdvertisingSet(cb) } }
        shortCallback = null
        val cb = advertisingCallback ?: return
        advertisingCallback = null
        runCatching { advertiser?.stopAdvertisingSet(cb) }
    }

    private fun shutdown() {
        handler.removeCallbacks(readvertise)
        stopAdvertising()
        photoServer.stop()
        if (btReceiverRegistered) {
            runCatching { unregisterReceiver(btStateReceiver) }
            btReceiverRegistered = false
        }
        BeaconStatus.set(BeaconStatus.State.OFF, R.string.beacon_off)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        EventLog.log(this, "Receveur : app retirée des applis récentes (le service doit continuer)")
        super.onTaskRemoved(rootIntent)
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        EventLog.log(this, "Receveur : délai du service au premier plan dépassé (type $fgsType), arrêt")
        shutdown()
    }

    override fun onDestroy() {
        EventLog.log(this, "Receveur : service détruit, batterie ${EventLog.battery(this)}")
        handler.removeCallbacks(heartbeat)
        handler.removeCallbacks(readvertise)
        stopAdvertising()
        photoServer.stop()
        if (btReceiverRegistered) runCatching { unregisterReceiver(btStateReceiver) }
        btReceiverRegistered = false
        if (BeaconStatus.state != BeaconStatus.State.OFF) BeaconStatus.set(BeaconStatus.State.OFF, R.string.beacon_off)
        super.onDestroy()
    }

    /** Met à jour la notification permanente : alerte quand le Bluetooth est coupé, normale sinon. */
    private fun updateNotification(btOff: Boolean) {
        runCatching {
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(btOff))
        }
    }

    private fun buildNotification(btOff: Boolean = false): android.app.Notification {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            // Importance normale pour que l'icône AirGive reste dans la barre d'état : Android la masque
            // pour les canaux silencieux (importance basse). Ni son, ni vibration, ni pastille sur l'icône de l'app.
            // Android fige ces réglages à la création du canal, d'où un nouvel identifiant et la suppression des anciens.
            OLD_CHANNEL_IDS.forEach { nm.deleteNotificationChannel(it) }
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, getString(R.string.notif_channel), NotificationManager.IMPORTANCE_DEFAULT)
                    .apply {
                        setShowBadge(false)
                        setSound(null, null)
                        enableVibration(false)
                        enableLights(false)
                    },
            )
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, ReceiverBeaconService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(if (btOff) R.string.notif_bt_off_title else R.string.notif_title))
            .setContentText(getString(if (btOff) R.string.notif_bt_off_text else R.string.notif_text))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(open)
            .addAction(0, getString(R.string.notif_stop), stop)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "visible_barre_etat"
        private val OLD_CHANNEL_IDS = listOf("visible", "visible_sans_pastille")
        private const val NOTIFICATION_ID = 1
        const val ACTION_STOP = "app.airgive.STOP"
        const val ACTION_REFRESH = "app.airgive.REFRESH"

        fun start(context: Context) {
            BeaconStatus.set(BeaconStatus.State.STARTING, R.string.beacon_starting)
            ContextCompat.startForegroundService(context, Intent(context, ReceiverBeaconService::class.java))
        }

        fun stop(context: Context) {
            context.startService(Intent(context, ReceiverBeaconService::class.java).setAction(ACTION_STOP))
        }

        fun refresh(context: Context) {
            if (BeaconStatus.active) {
                context.startService(Intent(context, ReceiverBeaconService::class.java).setAction(ACTION_REFRESH))
            }
        }
    }
}
