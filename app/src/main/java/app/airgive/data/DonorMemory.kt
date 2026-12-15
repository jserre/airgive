package app.airgive.data

import android.content.Context
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/**
 * Ce dont le donneur se souvient, sur son téléphone uniquement :
 * - les **favoris**, choisis par lui, gardés jusqu'à ce qu'il les retire ;
 * - les **personnes croisées**, effacées automatiquement au bout de [CROSSED_KEEP_MS] (48 h).
 *
 * Clé d'une personne : son lien Lydia. L'identifiant Bluetooth peut changer un jour (point ouvert),
 * le lien Lydia, lui, est ce qui reçoit l'argent : deux annonces avec le même lien sont la même personne.
 * L'identifiant Bluetooth est gardé à côté, pour la photo et pour « Masquer ».
 *
 * Garde-fous (décision de Jérôme, 12 décembre 2026) : aucune position, aucune heure précise
 * (on garde l'heure arrondie, on n'affiche que « ce matin », « hier soir »…), aucune notification,
 * et un receveur peut refuser d'apparaître dans les listes « croisés ».
 */
class DonorMemory(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("airgive_memoire", Context.MODE_PRIVATE)

    data class Known(
        val link: String,
        val id: String,
        val name: String,
        val thanks: String,
        val photoTag: String,
        /** Favoris : date d'ajout. Croisés : dernier passage, arrondi à l'heure. */
        val time: Long,
    ) {
        fun toReceiver(subtitle: String?, photoPath: String?) = NearbyReceiver(
            id = id, name = name, proximity = Proximity.FAR, thanks = thanks, lydiaLink = link,
            avatarSeed = id.hashCode(), photoPath = photoPath, subtitle = subtitle,
        )
    }

    var favorites: List<Known>
        get() = read(KEY_FAVORITES)
        private set(v) = write(KEY_FAVORITES, v)

    /** Personnes croisées depuis moins de 48 h, la plus récente en tête. */
    val crossed: List<Known>
        get() {
            val limit = System.currentTimeMillis() - CROSSED_KEEP_MS
            val all = read(KEY_CROSSED)
            val kept = all.filter { it.time >= limit }
            if (kept.size != all.size) write(KEY_CROSSED, kept)
            return kept.sortedByDescending { it.time }
        }

    /** Le donneur peut couper la liste des croisés (activée par défaut). */
    var keepCrossed: Boolean
        get() = prefs.getBoolean("keep_crossed", true)
        set(v) {
            prefs.edit { putBoolean("keep_crossed", v) }
            if (!v) clearCrossed()
        }

    fun isFavorite(link: String) = favorites.any { it.link == link.trim() }

    fun addFavorite(r: NearbyReceiver, photoTag: String = r.photoTag) {
        val link = r.lydiaLink.trim()
        if (link.isBlank()) return
        favorites = favorites.filter { it.link != link } +
            Known(link, r.id, r.name, r.thanks, photoTag, System.currentTimeMillis())
    }

    fun removeFavorite(link: String) {
        favorites = favorites.filter { it.link != link.trim() }
    }

    /** Retire une personne de partout (après « Masquer » ou « Signaler »). */
    fun forget(id: String, link: String) {
        favorites = favorites.filter { it.id != id && it.link != link.trim() }
        write(KEY_CROSSED, read(KEY_CROSSED).filter { it.id != id && it.link != link.trim() })
    }

    fun clearCrossed() = prefs.edit { remove(KEY_CROSSED) }

    fun clearFavorites() = prefs.edit { remove(KEY_FAVORITES) }

    /**
     * Appelé à chaque mise à jour de la liste « Près de vous » (une fois par seconde).
     * N'écrit que si quelque chose change : nouvelle personne, nouvelle heure, prénom ou photo modifiés.
     * Seules comptent les personnes à moins de 10 m environ qui n'ont pas refusé la liste.
     * Met aussi à jour le prénom, le message et la photo des favoris recroisés. Renvoie vrai si quelque chose a changé.
     */
    fun noteSeen(list: List<NearbyReceiver>): Boolean {
        if (list.isEmpty()) return false
        var any = false
        val hour = roundToHour(System.currentTimeMillis())
        if (keepCrossed) {
            val current = read(KEY_CROSSED).associateBy { it.link }.toMutableMap()
            var changed = false
            list.forEach { r ->
                val link = r.lydiaLink.trim()
                if (link.isBlank()) return@forEach
                if (!r.listed) {
                    // La personne a refusé la liste : on retire ce qu'on aurait gardé d'elle.
                    if (current.remove(link) != null) changed = true
                    return@forEach
                }
                if (r.proximity == Proximity.FAR) return@forEach
                val next = Known(link, r.id, r.name, r.thanks, r.photoTag, hour)
                if (current[link] != next) { current[link] = next; changed = true }
            }
            if (changed) { write(KEY_CROSSED, current.values.toList()); any = true }
        }
        val favs = favorites
        var favChanged = false
        val updated = favs.map { f ->
            val r = list.firstOrNull { it.lydiaLink.trim() == f.link } ?: return@map f
            val next = f.copy(id = r.id, name = r.name, thanks = r.thanks, photoTag = r.photoTag.ifBlank { f.photoTag })
            if (next != f) favChanged = true
            next
        }
        if (favChanged) { favorites = updated; any = true }
        return any
    }

    private fun read(key: String): List<Known> = runCatching {
        val arr = JSONArray(prefs.getString(key, "[]"))
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Known(
                o.getString("lien"), o.optString("id"), o.optString("prenom"), o.optString("message"),
                o.optString("photo"), o.optLong("t"),
            )
        }
    }.getOrDefault(emptyList())

    private fun write(key: String, list: List<Known>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(
                JSONObject().put("lien", it.link).put("id", it.id).put("prenom", it.name)
                    .put("message", it.thanks).put("photo", it.photoTag).put("t", it.time),
            )
        }
        prefs.edit { putString(key, arr.toString()) }
    }

    companion object {
        private const val KEY_FAVORITES = "favoris"
        private const val KEY_CROSSED = "croises"
        /** Durée de la liste des croisés : 48 h, choix de Jérôme (15 déc. 2026, d'abord 24 h). Garde-fou : jamais plus. */
        const val CROSSED_KEEP_MS = 48 * 3600_000L

        fun roundToHour(time: Long) = time - time % 3600_000L

        /**
         * Moment du passage, volontairement flou. Renvoie une clé de texte :
         * 0 cette nuit, 1 ce matin, 2 cet après-midi, 3 ce soir, 4 hier soir, 5 hier après-midi, 6 hier matin,
         * 7 avant-hier (la liste garde 48 h).
         */
        fun momentOf(time: Long, now: Long = System.currentTimeMillis()): Int {
            val c = Calendar.getInstance().apply { timeInMillis = time }
            val n = Calendar.getInstance().apply { timeInMillis = now }
            val sameDay = c.get(Calendar.YEAR) == n.get(Calendar.YEAR) &&
                c.get(Calendar.DAY_OF_YEAR) == n.get(Calendar.DAY_OF_YEAR)
            val y = Calendar.getInstance().apply { timeInMillis = now; add(Calendar.DAY_OF_YEAR, -1) }
            val yesterday = c.get(Calendar.YEAR) == y.get(Calendar.YEAR) &&
                c.get(Calendar.DAY_OF_YEAR) == y.get(Calendar.DAY_OF_YEAR)
            val h = c.get(Calendar.HOUR_OF_DAY)
            return if (sameDay) when {
                h < 6 -> 0
                h < 12 -> 1
                h < 18 -> 2
                else -> 3
            } else if (!yesterday) 7 else when {
                h >= 18 -> 4
                h >= 12 -> 5
                else -> 6
            }
        }
    }
}
