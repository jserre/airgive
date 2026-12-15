package app.airgive.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.airgive.R

/** Couleurs dans res/values/colors.xml. Contrastes forts, lisible en plein soleil. */
@Composable
fun AirGiveTheme(content: @Composable () -> Unit) {
    val colors = lightColorScheme(
        primary = colorResource(R.color.brand),
        onPrimary = colorResource(R.color.on_brand),
        secondary = colorResource(R.color.success),
        onSecondary = colorResource(R.color.on_brand),
        background = colorResource(R.color.background),
        onBackground = colorResource(R.color.text),
        surface = colorResource(R.color.background),
        onSurface = colorResource(R.color.text),
        surfaceVariant = colorResource(R.color.card),
        onSurfaceVariant = colorResource(R.color.text),
        error = colorResource(R.color.error),
    )
    val typography = Typography(
        displaySmall = TextStyle(fontSize = 40.sp, fontWeight = FontWeight.Black),
        headlineMedium = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.Bold),
        titleLarge = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.Bold),
        bodyLarge = TextStyle(fontSize = 20.sp, lineHeight = 28.sp),
        bodyMedium = TextStyle(fontSize = 18.sp, lineHeight = 24.sp),
        labelLarge = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold),
    )
    MaterialTheme(colorScheme = colors, typography = typography, content = content)
}
