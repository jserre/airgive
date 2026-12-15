package app.airgive.ui

import android.graphics.BitmapFactory
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.Alignment
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.io.File

private val backgrounds = listOf(0xFFFFC857, 0xFF7FD1AE, 0xFF8EC5FF, 0xFFFF9F9F).map { Color(it) }
private val skins = listOf(0xFF8D5524, 0xFFF1C27D, 0xFFC68642, 0xFFE0AC69).map { Color(it) }
private val hairs = listOf(0xFF1B1B1B, 0xFF7A4A1E, 0xFF3B2A1A, 0xFFB0B0B0).map { Color(it) }

/** Avatar illustré, dessiné : jamais la photo d'une vraie personne pour les données simulées. */
@Composable
fun IllustratedAvatar(seed: Int, size: Dp, modifier: Modifier = Modifier) {
    val i = Math.floorMod(seed, backgrounds.size)
    Canvas(modifier.size(size).clip(CircleShape)) {
        val w = this.size.width
        drawRect(backgrounds[i])
        // Épaules
        drawOval(Color(0xFF26324D), Offset(w * 0.15f, w * 0.72f), Size(w * 0.7f, w * 0.6f))
        // Visage
        drawCircle(skins[i], radius = w * 0.24f, center = Offset(w / 2, w * 0.45f))
        // Cheveux
        drawArc(hairs[i], 180f, 180f, true, Offset(w * 0.26f, w * 0.2f), Size(w * 0.48f, w * 0.4f))
        // Yeux
        drawCircle(Color(0xFF1B1B1B), radius = w * 0.022f, center = Offset(w * 0.42f, w * 0.46f))
        drawCircle(Color(0xFF1B1B1B), radius = w * 0.022f, center = Offset(w * 0.58f, w * 0.46f))
        // Sourire
        drawArc(
            Color(0xFF1B1B1B), 20f, 140f, false,
            Offset(w * 0.42f, w * 0.47f), Size(w * 0.16f, w * 0.1f),
            style = Stroke(width = w * 0.018f),
        )
    }
}

/** Photo du receveur si elle existe, sinon avatar illustré. */
@Composable
fun ProfilePicture(photo: File?, seed: Int, size: Dp, version: Int = 0, modifier: Modifier = Modifier) {
    val bitmap = remember(photo?.path, version) {
        if (photo == null || !photo.exists()) null else runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(photo.path, bounds)
            var sample = 1
            while (bounds.outWidth / sample > 800 || bounds.outHeight / sample > 800) sample *= 2
            BitmapFactory.decodeFile(photo.path, BitmapFactory.Options().apply { inSampleSize = sample })
                ?.asImageBitmap()
        }.getOrNull()
    }
    if (bitmap != null) {
        Image(bitmap, null, modifier.size(size).clip(CircleShape), contentScale = ContentScale.Crop)
    } else {
        IllustratedAvatar(seed, size, modifier)
    }
}

/**
 * Portrait d'un receveur vu par un donneur. Si une photo est annoncée, un rond gris neutre
 * l'attend (2 à 3 secondes à la première rencontre), puis la photo apparaît en fondu.
 * Sans photo : avatar dessiné.
 */
@Composable
fun ReceiverPicture(photoPath: String?, photoExpected: Boolean, seed: Int, size: Dp, modifier: Modifier = Modifier) {
    if (!photoExpected && photoPath == null) {
        IllustratedAvatar(seed, size, modifier)
        return
    }
    Crossfade(targetState = photoPath, animationSpec = tween(400), label = "photo") { path ->
        val file = path?.let { File(it) }
        if (file != null && file.exists()) {
            ProfilePicture(file, seed, size, modifier = modifier)
        } else {
            Box(
                modifier.size(size).clip(CircleShape).background(Color(0xFFD9D9D9)),
                contentAlignment = Alignment.Center,
            ) {
                // Indicateur de chargement, pendant que la photo arrive.
                CircularProgressIndicator(
                    modifier = Modifier.size(size / 3),
                    color = Color(0xFF6B6B6B),
                    strokeWidth = size / 30,
                )
            }
        }
    }
}

/** Portrait d'une personne vue par un donneur : le profil de démo a sa photo et son anneau, les autres leur photo ou un avatar. */
@Composable
fun PersonPicture(r: app.airgive.data.NearbyReceiver, size: Dp, modifier: Modifier = Modifier) {
    if (app.airgive.data.Trial.isTrial(r.id)) TrialAvatar(size, modifier)
    else ReceiverPicture(r.photoPath, r.photoExpected, r.avatarSeed, size, modifier)
}

/**
 * Profil de « Démo / Tester un don » : photo de Jérôme, cerclée d'orange, avec un bandeau
 * « Démo - Test de don » écrit le long du bas de l'avatar (à la manière des anneaux LinkedIn).
 * En petit (miniatures), le texte serait illisible : seuls l'anneau et le bandeau restent.
 */
@Composable
fun TrialAvatar(size: Dp, modifier: Modifier = Modifier) {
    val label = androidx.compose.ui.res.stringResource(app.airgive.R.string.trial_avatar_band)
    val band = androidx.compose.ui.res.colorResource(app.airgive.R.color.trial)
    val showText = size >= 64.dp
    Box(modifier.size(size)) {
        Image(
            androidx.compose.ui.res.painterResource(app.airgive.R.drawable.trial_jerome), null,
            Modifier.size(size).clip(CircleShape), contentScale = ContentScale.Crop,
        )
        Canvas(Modifier.size(size)) {
            val w = this.size.width
            val stroke = w * 0.15f
            val r = w / 2 - stroke / 2
            drawCircle(band, radius = w / 2 - w * 0.02f, style = Stroke(width = w * 0.04f))
            drawArc(
                band, 25f, 130f, false,
                Offset(stroke / 2, stroke / 2), Size(2 * r, 2 * r),
                style = Stroke(width = stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round),
            )
            if (showText) {
                val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.WHITE
                    typeface = android.graphics.Typeface.DEFAULT_BOLD
                    textSize = stroke * 0.6f
                }
                // Arc parcouru de gauche à droite par le bas : le texte se lit à l'endroit.
                val path = android.graphics.Path().apply {
                    addArc(android.graphics.RectF(stroke / 2, stroke / 2, w - stroke / 2, w - stroke / 2), 160f, -140f)
                }
                val arcLength = (Math.PI * 2 * r * 140 / 360).toFloat()
                val textWidth = paint.measureText(label)
                if (textWidth > arcLength * 0.95f) paint.textSize *= arcLength * 0.95f / textWidth
                val fm = paint.fontMetrics
                drawContext.canvas.nativeCanvas.drawTextOnPath(
                    label, path, (arcLength - paint.measureText(label)) / 2, -(fm.ascent + fm.descent) / 2, paint,
                )
            }
        }
    }
}

