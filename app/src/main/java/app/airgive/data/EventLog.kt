package app.airgive.data

import android.content.Context
import android.os.BatteryManager
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Journal local (fichier sur le téléphone, jamais envoyé ailleurs sauf partage manuel).
 * Sert à comprendre qui « lâche » : la diffusion du receveur ou la recherche du donneur.
 */
object EventLog {
    private const val FILE = "journal.txt"
    private const val MAX_LINES = 3000

    @Synchronized
    fun log(context: Context, message: String) {
        Log.i("AirGive", message)
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.FRANCE).format(Date())
        val f = File(context.applicationContext.filesDir, FILE)
        runCatching {
            f.appendText("$stamp · $message\n")
            if (f.length() > 400_000) {
                val lines = f.readLines()
                f.writeText(lines.takeLast(MAX_LINES).joinToString("\n", postfix = "\n"))
            }
        }
    }

    fun read(context: Context): String =
        runCatching { File(context.applicationContext.filesDir, FILE).readText() }.getOrDefault("")

    fun clear(context: Context) {
        File(context.applicationContext.filesDir, FILE).delete()
    }

    fun battery(context: Context): String {
        val bm = context.getSystemService(BatteryManager::class.java) ?: return "?"
        return "${bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)} %"
    }
}
