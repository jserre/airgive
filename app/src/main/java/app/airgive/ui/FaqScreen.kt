package app.airgive.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.airgive.R

/** Lien discret vers les questions fréquentes, sous le lien Paramètres. */
@Composable
fun FaqLink(onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.faq_link), style = MaterialTheme.typography.bodyMedium)
    }
}

/** Une question : on touche pour déplier la réponse. Dans les textes, « question|réponse ». */
@Composable
private fun FaqItem(entry: String, initiallyOpen: Boolean = false, onToggle: (Boolean) -> Unit = {}) {
    // « {pc} » remplace le signe pour cent, que l'outil de compilation Android prend pour un code de mise en forme.
    val text = entry.replace("{pc}", "%")
    val question = text.substringBefore('|').trim()
    val answer = text.substringAfter('|').trim()
    var open by rememberSaveable(question) { mutableStateOf(initiallyOpen) }
    Column(
        Modifier
            .fillMaxWidth()
            .clickable { open = !open; onToggle(open) }
            .padding(vertical = 10.dp),
    ) {
        Text((if (open) "▾ " else "▸ ") + question, style = MaterialTheme.typography.titleMedium)
        AnimatedVisibility(open) {
            Text(answer, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 8.dp))
        }
    }
    HorizontalDivider()
}

@Composable
private fun FaqSection(title: Int, entries: Int, firstOpen: Boolean = false, onFirstToggle: (Boolean) -> Unit = {}) {
    Text(stringResource(title), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 12.dp))
    stringArrayResource(entries).forEachIndexed { i, entry ->
        if (i == 0) FaqItem(entry, firstOpen, onFirstToggle) else FaqItem(entry)
    }
}

/** Questions fréquentes. La section du mode en cours ([giver]) passe en premier. */
@Composable
fun FaqScreen(
    giver: Boolean,
    introOpen: Boolean,
    demo: Boolean,
    onToggleDemo: () -> Unit,
    onIntroToggle: (Boolean) -> Unit,
    onBack: () -> Unit,
) = ScreenFrame(demo, onToggleDemo) {
    Text(stringResource(R.string.faq_title), style = MaterialTheme.typography.headlineMedium)
    // La première question (« À quoi sert AirGive ? ») est dépliée tant que l'utilisateur ne l'a pas repliée.
    FaqSection(R.string.faq_section_all, R.array.faq_all, introOpen, onIntroToggle)
    if (giver) {
        FaqSection(R.string.faq_section_donor, R.array.faq_donor)
        FaqSection(R.string.faq_section_receiver, R.array.faq_receiver)
    } else {
        FaqSection(R.string.faq_section_receiver, R.array.faq_receiver)
        FaqSection(R.string.faq_section_donor, R.array.faq_donor)
    }
    SecondaryButton(stringResource(R.string.back), onBack)
}
