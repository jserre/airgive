package app.airgive.beacon

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import app.airgive.data.Store
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.zip.CRC32

/**
 * Partage de la photo du receveur. Le signal Bluetooth est trop petit pour une photo (190 octets) :
 * le donneur se connecte brièvement au téléphone du receveur et la télécharge par morceaux.
 * Rien ne passe par Internet.
 */
object PhotoShare {
    val SERVICE: UUID = UUID.fromString("7a1e0001-5c2b-4c8e-9a6f-0a1b2c3d4e5f")
    val PHOTO: UUID = UUID.fromString("7a1e0002-5c2b-4c8e-9a6f-0a1b2c3d4e5f")
    /** Profil complet du receveur, lisible par connexion : pour les appareils Apple qui ne lisent pas le message étendu. */
    val PROFILE: UUID = UUID.fromString("7a1e0003-5c2b-4c8e-9a6f-0a1b2c3d4e5f")
    /** Descripteur Bluetooth standard qui sert à s'abonner aux envois d'une caractéristique. */
    val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    /** Taille d'un morceau : sous la limite Bluetooth de 512 octets par lecture. */
    const val CHUNK = 480
    private const val SIDE = 320
    private const val MAX_BYTES = 16_000

    /** Connexion Bluetooth autorisée ? (même groupe « Appareils à proximité » que le reste.) */
    fun hasConnect(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    /** Version carrée 320 × 320 de la photo de profil (24 000 octets au plus), ou null sans photo. */
    fun thumb(context: Context): ByteArray? {
        val photo = Store(context).photoFile
        val thumb = File(context.applicationContext.filesDir, "profile_thumb_320w.img")
        if (!photo.exists()) {
            thumb.delete()
            return null
        }
        if (thumb.exists() && thumb.lastModified() >= photo.lastModified()) return thumb.readBytes()
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(photo.path, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= SIDE && bounds.outHeight / (sample * 2) >= SIDE) sample *= 2
            val full = BitmapFactory.decodeFile(photo.path, BitmapFactory.Options().apply { inSampleSize = sample })
                ?: return null
            val side = minOf(full.width, full.height)
            val square = Bitmap.createBitmap(full, (full.width - side) / 2, (full.height - side) / 2, side, side)
            val small = Bitmap.createScaledBitmap(square, SIDE, SIDE, true)
            var quality = 78
            var bytes: ByteArray
            do {
                val out = ByteArrayOutputStream()
                // WebP : à netteté égale, environ un tiers plus léger que le JPEG, donc plus vite transmis.
                @Suppress("DEPRECATION")
                val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Bitmap.CompressFormat.WEBP_LOSSY
                else Bitmap.CompressFormat.JPEG
                small.compress(format, quality, out)
                bytes = out.toByteArray()
                quality -= 10
            } while (bytes.size > MAX_BYTES && quality >= 25)
            thumb.writeBytes(bytes)
            bytes
        }.getOrNull()
    }

    /**
     * Aperçu minuscule de la photo : 4 × 4 points de couleur, écrits en 48 caractères.
     * Il voyage dans le signal Bluetooth lui-même, donc le donneur voit tout de suite
     * une version floue, avant même de se connecter pour télécharger la vraie photo.
     */
    fun preview(thumb: ByteArray): String = runCatching {
        val full = BitmapFactory.decodeByteArray(thumb, 0, thumb.size) ?: return ""
        val tiny = Bitmap.createScaledBitmap(full, PREVIEW_SIDE, PREVIEW_SIDE, true)
        val out = StringBuilder()
        for (y in 0 until PREVIEW_SIDE) for (x in 0 until PREVIEW_SIDE) {
            val c = tiny.getPixel(x, y)
            out.append(Integer.toHexString((c shr 20) and 0xF))
                .append(Integer.toHexString((c shr 12) and 0xF))
                .append(Integer.toHexString((c shr 4) and 0xF))
        }
        out.toString()
    }.getOrDefault("")

    /** Reconstruit l'image 4 × 4 de l'aperçu, ou null si le texte n'est pas valide. */
    fun previewBitmap(preview: String?): Bitmap? {
        if (preview == null || preview.length != PREVIEW_SIDE * PREVIEW_SIDE * 3) return null
        return runCatching {
            val pixels = IntArray(PREVIEW_SIDE * PREVIEW_SIDE) { i ->
                val r = Character.digit(preview[i * 3], 16) * 17
                val g = Character.digit(preview[i * 3 + 1], 16) * 17
                val b = Character.digit(preview[i * 3 + 2], 16) * 17
                require(r >= 0 && g >= 0 && b >= 0)
                (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
            Bitmap.createBitmap(pixels, PREVIEW_SIDE, PREVIEW_SIDE, Bitmap.Config.ARGB_8888)
        }.getOrNull()
    }

    const val PREVIEW_SIDE = 4

    /** Empreinte courte de la photo : si elle change, le donneur la télécharge à nouveau. */
    fun tag(bytes: ByteArray): String {
        val crc = CRC32().apply { update(bytes) }.value
        return String.format("%04x", crc and 0xFFFF)
    }

    private const val KEEP_MS = 365L * 24 * 3600 * 1000

    private fun photoDir(context: Context) = File(context.applicationContext.filesDir, "photos")

    /** Nombre de photos de receveurs gardées sur ce téléphone. */
    fun cachedCount(context: Context): Int = photoDir(context).listFiles()?.size ?: 0

    /** Efface toutes les photos de receveurs gardées sur ce téléphone. */
    fun clearCache(context: Context) {
        photoDir(context).listFiles()?.forEach { it.delete() }
    }

    /** Efface les photos des personnes pas recroisées depuis 12 mois. */
    fun purgeOld(context: Context) {
        val limit = System.currentTimeMillis() - KEEP_MS
        photoDir(context).listFiles()?.filter { it.lastModified() < limit }?.forEach { it.delete() }
    }

    /** La personne vient d'être recroisée : on repousse l'échéance des 12 mois (une fois par jour au plus). */
    fun markSeen(file: File) {
        val now = System.currentTimeMillis()
        if (now - file.lastModified() > 24 * 3600 * 1000L) file.setLastModified(now)
    }

    /** Copie de la photo d'un receveur, gardée sur le téléphone du donneur. */
    fun cacheFile(context: Context, id: String, tag: String): File {
        val dir = File(context.applicationContext.filesDir, "photos").apply { mkdirs() }
        val safe = (id + "_" + tag).filter { it.isLetterOrDigit() || it == '_' || it == '-' }
        return File(dir, "$safe.jpg")
    }
}
