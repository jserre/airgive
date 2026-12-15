package app.airgive.lydia

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import app.airgive.MainActivity
import app.airgive.R
import app.airgive.ui.euros

/**
 * Notifications de don d'AirGive, avec un son de pièces qui dépend du montant :
 * « Don reçu » chez le receveur, « Don confirmé » chez le donneur.
 *
 * Android n'attache qu'un son fixe à un canal de notification. Pour choisir le son selon le
 * montant, le canal est muet et l'app joue le son elle-même, sur le volume des notifications,
 * et seulement si le téléphone l'autorise (voir [mayPlay]).
 *
 * Sons : « Clinking Coins 9 » et « Clinking Coins 10 » d'AleXZavesa (freesound.org), licence
 * CC BY 4.0. L'auteur est crédité dans la FAQ de l'app et dans les mentions légales du site.
 */
object DonationNotifier {
    private const val RECEIVED_CHANNEL = "dons_recus_v1"
    private const val CONFIRMED_CHANNEL = "dons_confirmes_v1"

    // Lydia sonne au même instant chez le receveur : on laisse passer son propre son.
    private const val LYDIA_DELAY_MS = 1500L

    private val main = Handler(Looper.getMainLooper())

    /** Chez le receveur : un don vient d'être repéré dans la notification Lydia (ou simulé). */
    fun notifyReceived(context: Context, cents: Int, delayMs: Long = LYDIA_DELAY_MS) {
        val app = context.applicationContext
        main.postDelayed({
            runCatching {
                post(
                    app, RECEIVED_CHANNEL, R.string.received_notif_channel,
                    (System.currentTimeMillis() % 100_000).toInt() + 200_000,
                    app.getString(R.string.received_notif_title),
                    app.getString(R.string.received_notif_text, euros(cents)),
                    cents,
                )
            }
        }, delayMs)
    }

    /**
     * Chez le donneur : le téléphone du receveur vient de confirmer le don.
     * L'app est à l'écran : le son passe par [playCoins], même si les notifications sont refusées.
     * [sound] est faux quand le donneur a déjà entendu les pièces en répondant « Oui ».
     */
    fun notifyConfirmed(context: Context, id: Int, text: String, cents: Int, sound: Boolean = true) {
        val app = context.applicationContext
        runCatching {
            // L'ancien canal « dons » sonnait avec le son par défaut du téléphone.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                app.getSystemService(NotificationManager::class.java).deleteNotificationChannel("dons")
            }
            post(
                app, CONFIRMED_CHANNEL, R.string.confirm_notif_channel, id,
                app.getString(R.string.confirm_notif_title), text, cents, sound = false,
            )
        }
        if (sound) playCoins(app, cents)
    }

    /**
     * Son de pièces joué par l'app à l'écran (don confirmé, « Oui, c'est passé », démos).
     * Comme une notification ordinaire : seulement si la sonnerie est active et « Ne pas déranger » inactif.
     */
    fun playCoins(context: Context, cents: Int) {
        val app = context.applicationContext
        runCatching {
            if (!ringerAllows(app, app.getSystemService(NotificationManager::class.java))) return
            play(app, soundFor(cents))
        }
    }

    private fun post(
        context: Context, channelId: String, channelName: Int, id: Int, title: String, text: String, cents: Int,
        sound: Boolean = true,
    ) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val nm = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, context.getString(channelName), NotificationManager.IMPORTANCE_DEFAULT)
            channel.setSound(null, null) // muet : le son de pièce est joué par l'app
            nm.createNotificationChannel(channel)
        }
        val open = PendingIntent.getActivity(
            context, 3, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        nm.notify(
            id,
            NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(text)
                .setSilent(false)
                .setSound(null)
                .setAutoCancel(true)
                .setContentIntent(open)
                .build(),
        )
        if (sound && mayPlay(context, nm, channelId)) play(context, soundFor(cents))
    }

    /**
     * 1 € et 2 € : quelques pièces. 5 € : une poignée de pièces.
     * Lydia annonce parfois le montant frais compris (2,10 €, 5,13 €) : on classe par tranche.
     */
    fun soundFor(cents: Int): Int = if (cents < 350) R.raw.pieces else R.raw.pieces_5

    /**
     * Le son n'est joué que si une notification ordinaire aurait sonné : sonnerie active
     * (ni silencieux ni vibreur), « Ne pas déranger » inactif, notifications d'AirGive
     * et de cette catégorie non coupées par la personne.
     */
    private fun mayPlay(context: Context, nm: NotificationManager, channelId: String): Boolean {
        if (!ringerAllows(context, nm)) return false
        if (!nm.areNotificationsEnabled()) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val importance = nm.getNotificationChannel(channelId)?.importance ?: return false
            if (importance < NotificationManager.IMPORTANCE_DEFAULT) return false
        }
        return true
    }

    /** Sonnerie active (ni silencieux ni vibreur) et « Ne pas déranger » inactif. */
    private fun ringerAllows(context: Context, nm: NotificationManager): Boolean {
        val audio = context.getSystemService(AudioManager::class.java)
        if (audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return false
        return nm.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL
    }

    private fun play(context: Context, sound: Int) {
        val pool = SoundPool.Builder()
            .setMaxStreams(1)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            .build()
        pool.setOnLoadCompleteListener { p, soundId, status ->
            if (status == 0) runCatching { p.play(soundId, 1f, 1f, 1, 0, 1f) }
            main.postDelayed({ runCatching { p.release() } }, 4000)
        }
        pool.load(context, sound, 1)
    }
}
