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
import app.airgive.data.Store
import app.airgive.ui.euros

/**
 * Notifications de don d'AirGive, avec un son de pièces qui dépend du montant :
 * « Don reçu » chez le receveur ; « Don confirmé » chez le donneur, sans son (choix de Jérôme, 0.9.24).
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
    // Receveur qui préfère le son habituel du téléphone : canal avec le son par défaut.
    private const val RECEIVED_STANDARD_CHANNEL = "dons_recus_son_telephone_v1"
    private const val CONFIRMED_CHANNEL = "dons_confirmes_v1"

    // Lydia sonne au même instant chez le receveur : on laisse passer son propre son.
    private const val LYDIA_DELAY_MS = 1500L

    private val main = Handler(Looper.getMainLooper())

    /**
     * Chez le receveur : un don vient d'être repéré dans la notification Lydia (ou simulé).
     * [test] : notification d'essai lancée depuis les Paramètres, rien n'est compté.
     * Renvoie faux si les notifications d'AirGive sont refusées (rien ne s'affichera).
     */
    fun notifyReceived(context: Context, cents: Int, delayMs: Long = LYDIA_DELAY_MS, test: Boolean = false): Boolean {
        val app = context.applicationContext
        main.postDelayed({
            runCatching {
                val store = Store(app)
                val title = app.getString(if (test) R.string.test_notif_title else R.string.received_notif_title)
                val text = app.getString(if (test) R.string.test_notif_text else R.string.received_notif_text, euros(cents))
                val id = (System.currentTimeMillis() % 100_000).toInt() + 200_000
                if (store.coinsSound) {
                    post(app, RECEIVED_CHANNEL, R.string.received_notif_channel, id, title, text, cents, loud = store.coinsWhenSilent)
                } else {
                    post(app, RECEIVED_STANDARD_CHANNEL, R.string.received_standard_channel, id, title, text, cents, sound = false, phoneSound = true)
                }
            }
        }, delayMs)
        return canNotify(app)
    }

    /** Notifications d'AirGive autorisées (permission accordée et non coupées dans les réglages). */
    fun canNotify(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        return context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()
    }

    /** Chez le donneur : le téléphone du receveur vient de confirmer le don. Sans son : les pièces sont réservées au receveur. */
    fun notifyConfirmed(context: Context, id: Int, text: String) {
        val app = context.applicationContext
        runCatching {
            // L'ancien canal « dons » sonnait avec le son par défaut du téléphone.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                app.getSystemService(NotificationManager::class.java).deleteNotificationChannel("dons")
            }
            post(
                app, CONFIRMED_CHANNEL, R.string.confirm_notif_channel, id,
                app.getString(R.string.confirm_notif_title), text, 0, sound = false,
            )
        }
    }

    /**
     * [loud] : réglage receveur « Pièces même en vibreur ». Le son passe alors par le volume
     * multimédia, que le vibreur et le silencieux ne coupent pas ; « Ne pas déranger » le coupe toujours.
     * [phoneSound] : le canal garde le son de notification habituel du téléphone (pas de pièces).
     */
    private fun post(
        context: Context, channelId: String, channelName: Int, id: Int, title: String, text: String, cents: Int,
        sound: Boolean = true, loud: Boolean = false, phoneSound: Boolean = false,
    ) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val nm = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(channelId, context.getString(channelName), NotificationManager.IMPORTANCE_DEFAULT)
            if (!phoneSound) channel.setSound(null, null) // muet : le son de pièce est joué par l'app
            nm.createNotificationChannel(channel)
        }
        val open = PendingIntent.getActivity(
            context, 3, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setSilent(false)
            .setAutoCancel(true)
            .setContentIntent(open)
        if (phoneSound) builder.setDefaults(NotificationCompat.DEFAULT_SOUND) else builder.setSound(null)
        nm.notify(id, builder.build())
        if (sound && mayPlay(context, nm, channelId, loud)) play(context, soundFor(cents), loud)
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
    private fun mayPlay(context: Context, nm: NotificationManager, channelId: String, loud: Boolean): Boolean {
        if (loud) {
            if (nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL) return false
        } else if (!ringerAllows(context, nm)) return false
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

    // Garde une référence aux lecteurs en cours : sinon le ramasse-miettes peut libérer
    // le SoundPool avant la fin du chargement, et le son ne part jamais.
    private val pools = mutableSetOf<SoundPool>()

    private fun play(context: Context, sound: Int, loud: Boolean = false) {
        val pool = SoundPool.Builder()
            .setMaxStreams(1)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(if (loud) AudioAttributes.USAGE_MEDIA else AudioAttributes.USAGE_NOTIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            .build()
        pools += pool
        pool.setOnLoadCompleteListener { p, soundId, status ->
            if (status == 0) runCatching { p.play(soundId, 1f, 1f, 1, 0, 1f) }
            main.postDelayed({ runCatching { p.release() }; pools -= p }, 4000)
        }
        pool.load(context, sound, 1)
    }
}
