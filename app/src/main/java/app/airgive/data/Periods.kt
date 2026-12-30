package app.airgive.data

import java.util.Calendar

/** Débuts de périodes (heure du téléphone) pour les synthèses de l'accueil. La semaine commence le lundi. */
class Periods(now: Long = System.currentTimeMillis()) {
    val today: Long
    val week: Long
    val month: Long
    val lastMonth: Long
    private val monthIndex: Int

    init {
        val c = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        today = c.timeInMillis
        monthIndex = c.get(Calendar.YEAR) * 12 + c.get(Calendar.MONTH)
        val w = c.clone() as Calendar
        // Lundi = 0 … dimanche = 6.
        w.add(Calendar.DAY_OF_MONTH, -((w.get(Calendar.DAY_OF_WEEK) + 5) % 7))
        week = w.timeInMillis
        val m = c.clone() as Calendar
        m.set(Calendar.DAY_OF_MONTH, 1)
        month = m.timeInMillis
        m.add(Calendar.MONTH, -1)
        lastMonth = m.timeInMillis
    }

    /** Nombre de mois de calendrier entre [time] et maintenant (0 = ce mois-ci, 1 = le mois dernier…). */
    fun monthsAgo(time: Long): Int {
        val c = Calendar.getInstance().apply { timeInMillis = time }
        return monthIndex - (c.get(Calendar.YEAR) * 12 + c.get(Calendar.MONTH))
    }
}
