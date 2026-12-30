package app.airgive.lydia

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import app.airgive.beacon.ReceiverBeaconService
import app.airgive.data.EventLog
import app.airgive.data.Store

/**
 * Reçoit les notifications du téléphone et ne garde QUE celles de Lydia.
 * Toutes les autres sont ignorées immédiatement : ni lues, ni stockées, ni journalisées.
 */
class LydiaListenerService : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null || sbn.packageName !in LydiaNotifications.PACKAGES) return

        val extras = sbn.notification?.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val text = (extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
            ?: extras.getCharSequence(Notification.EXTRA_TEXT))?.toString()

        val store = Store(this)
        // Une même notification peut être republiée (mise à jour) : on ne la compte qu'une fois.
        val dedupKey = "${sbn.key}|${sbn.postTime}|$title"
        if (!store.markLydiaSeen(dedupKey)) return

        store.logLydiaRaw(sbn.packageName, title, text)
        LydiaNotifications.parseReceivedCents(title, text)?.let {
            store.addReceivedDonation(it)
            // Met à jour le message Bluetooth : le donneur encore à proximité voit son don confirmé.
            EventLog.log(this, "Receveur : don repéré (${it} centimes), numéro ${store.donationSeq}")
            ReceiverBeaconService.refresh(this)
            DonationNotifier.notifyReceived(this, it)
        }
        LydiaNotifications.bump()
    }
}
