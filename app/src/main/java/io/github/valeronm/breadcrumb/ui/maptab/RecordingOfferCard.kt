package io.github.valeronm.breadcrumb.ui.maptab

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.valeronm.breadcrumb.R
import io.github.valeronm.breadcrumb.domain.recording.stalledText
import io.github.valeronm.breadcrumb.ui.format.recorderWords
import io.github.valeronm.breadcrumb.ui.record.SetupCard
import io.github.valeronm.breadcrumb.ui.record.SetupState
import io.github.valeronm.breadcrumb.ui.record.SetupStep

/**
 * Over the map, what keeps recording from running that the reader can act on, as [mapRecorder] decides it. Nothing
 * once recording is on and set up.
 */
@Composable
internal fun RecordingOfferCard(
    offer: RecordingOffer?,
    setup: SetupState,
    onTurnOn: () -> Unit,
    onGrant: (SetupStep) -> Unit,
    modifier: Modifier = Modifier,
) {
    when (offer) {
        RecordingOffer.TURN_ON -> MapPill(MaterialTheme.colorScheme.secondaryContainer, modifier) {
            Row(Modifier.padding(start = 24.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                // The message wraps before the button does: a verb broken over two lines reads as two words.
                Text(stringResource(R.string.maptab_recording_off), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f, fill = false))
                Spacer(Modifier.width(16.dp))
                Button(onClick = onTurnOn) { Text(stringResource(R.string.maptab_turn_on), maxLines = 1, softWrap = false) }
            }
        }

        RecordingOffer.SETUP -> SetupCard(setup, onGrant, modifier)

        // Not a button: only a restart cures it, which the app cannot do.
        RecordingOffer.STALLED -> MapPill(MaterialTheme.colorScheme.errorContainer, modifier) {
            val context = LocalContext.current
            val text = remember(context) { recorderWords(context).stalledText() }
            Column(Modifier.padding(horizontal = 24.dp, vertical = 12.dp)) {
                Text(text.title, style = MaterialTheme.typography.titleMedium)
                Text(text.detailLine(), style = MaterialTheme.typography.bodyMedium)
            }
        }

        null -> Unit
    }
}

/** A tone off the surface family, which all but vanishes against a basemap. */
@Composable
private fun MapPill(color: Color, modifier: Modifier, content: @Composable () -> Unit) {
    Surface(modifier, shape = CircleShape, color = color, shadowElevation = 3.dp, content = content)
}
