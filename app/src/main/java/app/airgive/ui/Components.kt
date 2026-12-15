package app.airgive.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.Image
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.airgive.R

/** Action « retour à l'accueil », fournie par l'activité : évite de la passer à chaque écran. */
val LocalGoHome = androidx.compose.runtime.staticCompositionLocalOf<() -> Unit> { {} }

/** Mode « Démo / Tester un don » : action pour en sortir, null hors de ce mode. */
val LocalTrialExit = androidx.compose.runtime.compositionLocalOf<(() -> Unit)?> { null }

/** Entrées du menu (les trois traits du bandeau), fournies par l'activité. Liste vide : pas de menu. */
val LocalMenu = androidx.compose.runtime.staticCompositionLocalOf<List<Pair<String, () -> Unit>>> { emptyList() }

/** Logo + nom de l'app. Un appui simple ramène à l'accueil. Le mode démo s'active depuis les Paramètres (7 touches sur le numéro de version, puis un code). */
@Composable
fun AppHeader(demo: Boolean, onToggleDemo: () -> Unit) {
    val goHome = androidx.compose.runtime.rememberUpdatedState(LocalGoHome.current)
    Column(Modifier.fillMaxWidth()) {
        // Bandeau bleu qui monte jusque sous la barre d'état du téléphone.
        Row(
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.primary)
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                Modifier.pointerInput(Unit) {
                    // Le mode démo ne s'active plus ici : voir le numéro de version dans les Paramètres.
                    detectTapGestures(onTap = { goHome.value() })
                },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(44.dp)
                        .background(MaterialTheme.colorScheme.primary, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        painterResource(R.drawable.ic_logo),
                        contentDescription = null,
                        modifier = Modifier.size(44.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
            }
            Spacer(Modifier.weight(1f))
            val menu = LocalMenu.current
            if (menu.isNotEmpty()) {
                var open by remember { mutableStateOf(false) }
                Box {
                    Text(
                        "☰",
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(onClickLabel = stringResource(R.string.menu_open)) { open = true }
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                        menu.forEach { (label, action) ->
                            DropdownMenuItem(
                                text = { Text(label, style = MaterialTheme.typography.bodyLarge) },
                                onClick = { open = false; action() },
                            )
                        }
                    }
                }
            }
        }
        val trialExit = LocalTrialExit.current
        if (trialExit != null) {
            // Bandeau du mode « Tester un don » : un appui n'importe où dessus quitte le mode.
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(colorResource(R.color.trial))
                    .clickable(onClickLabel = stringResource(R.string.trial_quit_label), onClick = trialExit)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.trial_banner),
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    stringResource(R.string.trial_quit),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    color = Color.White,
                )
            }
        }
        if (demo) {
            Text(
                stringResource(R.string.demo_banner),
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colorResource(R.color.demo))
                    .padding(vertical = 6.dp),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.Black,
            )
        }
    }
}

/**
 * Retour visuel à l'appui (demande de Jérôme, 15 déc. 2026) : en plus de l'onde de Material,
 * le bouton rétrécit légèrement tant que le doigt est posé, pour que l'appui se voie en plein soleil.
 */
@Composable
fun Modifier.pressScale(source: androidx.compose.foundation.interaction.MutableInteractionSource): Modifier {
    val pressed by source.collectIsPressedAsState()
    val scale by androidx.compose.animation.core.animateFloatAsState(if (pressed) 0.95f else 1f, label = "appui")
    return this.graphicsLayer { scaleX = scale; scaleY = scale }
}

/** Zone cliquable (carte d'une personne…) avec le même retour visuel que les boutons. */
fun Modifier.pressClickable(onClick: () -> Unit): Modifier = composed {
    val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    this
        .pressScale(source)
        .clickable(
            interactionSource = source,
            indication = androidx.compose.foundation.LocalIndication.current,
            onClick = onClick,
        )
}

/** Source d'appui à passer à un bouton Material, avec [pressScale] sur son Modifier. */
@Composable
fun rememberPress() = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }

/** Gabarit commun : en-tête, contenu défilant, marges confortables. */
@Composable
fun ScreenFrame(
    demo: Boolean,
    onToggleDemo: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        AppHeader(demo, onToggleDemo)
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            content = content,
        )
    }
}

@Composable
fun BigButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    color: Color = MaterialTheme.colorScheme.primary,
) {
    val press = rememberPress()
    Button(
        onClick = onClick,
        enabled = enabled,
        interactionSource = press,
        modifier = modifier
            .pressScale(press)
            .fillMaxWidth()
            .heightIn(min = 68.dp),
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color),
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }
}

@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val press = rememberPress()
    OutlinedButton(
        onClick = onClick,
        interactionSource = press,
        modifier = modifier
            .pressScale(press)
            .fillMaxWidth()
            .heightIn(min = 60.dp),
        shape = RoundedCornerShape(16.dp),
    ) {
        Text(text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
    }
}

/**
 * Bouton « Croisés récemment » ou « Mes favoris », avec les miniatures des deux premières personnes
 * superposées devant le texte (à la manière de LinkedIn).
 */
@Composable
fun PeopleButton(text: String, people: List<app.airgive.data.NearbyReceiver>, onClick: () -> Unit) {
    val press = rememberPress()
    OutlinedButton(
        onClick = onClick,
        interactionSource = press,
        modifier = Modifier
            .pressScale(press)
            .fillMaxWidth()
            .heightIn(min = 60.dp),
        shape = RoundedCornerShape(16.dp),
    ) {
        val shown = people.take(2)
        if (shown.isNotEmpty()) {
            Box {
                shown.forEachIndexed { i, r ->
                    PersonPicture(
                        r, 34.dp,
                        Modifier
                            .padding(start = (22 * i).dp)
                            .border(2.dp, Color.White, CircleShape),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
        }
        Text(text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
    }
}

/**
 * « Partager AirGive » (menu du bandeau) : l'écran de démarrage (fond bleu, avion et pièce, « AirGive. »)
 * avec un QR code « Installer AirGive » vers airgive.fr/app, qui renvoie vers le store du téléphone qui le scanne.
 * Un toucher n'importe où le referme. L'écran reste allumé tant qu'il est affiché.
 */
@Composable
fun ShareAirGiveOverlay(onClose: () -> Unit) {
    val view = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
    val closeLabel = stringResource(R.string.splash_close)
    Box(
        Modifier
            .fillMaxSize()
            .background(colorResource(R.color.brand))
            .clickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null,
                onClickLabel = closeLabel,
                onClick = onClose,
            )
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        Column(
            Modifier.align(Alignment.Center).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Image(
                painterResource(R.drawable.ic_launcher_foreground),
                contentDescription = "AirGive",
                modifier = Modifier.size(180.dp),
            )
            Image(
                painterResource(R.drawable.splash_branding),
                contentDescription = "AirGive. Donner, simplement.",
                modifier = Modifier.size(width = 220.dp, height = 88.dp),
            )
            Spacer(Modifier.heightIn(min = 24.dp))
            Image(
                painterResource(R.drawable.qr_install),
                contentDescription = stringResource(R.string.share_install),
                modifier = Modifier.size(200.dp).clip(RoundedCornerShape(16.dp)),
            )
            Text(
                stringResource(R.string.share_install),
                color = Color.White,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 16.dp),
            )
        }
    }
}

/** Démo « Tester un don » : liseré de couleur tout autour de l'écran. Ne capte aucun toucher. */
@Composable
fun TrialBorder() {
    Box(
        Modifier
            .fillMaxSize()
            .border(5.dp, colorResource(R.color.trial)),
    )
}

/** Affiche [content], et [overlay] par-dessus quand [show] est vrai. */
@Composable
fun WithOverlay(show: Boolean, overlay: @Composable () -> Unit, content: @Composable () -> Unit) {
    Box {
        content()
        if (show) overlay()
    }
}
