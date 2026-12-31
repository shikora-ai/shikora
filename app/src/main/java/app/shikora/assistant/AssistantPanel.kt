package app.shikora.assistant

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.shikora.R
import app.shikora.ui.ShikoraTheme
import app.shikora.ui.messageRes
import app.shikora.voice.SessionState

@Composable
fun AssistantPanel(
    state: SessionState,
    block: AssistantBlock?,
    onStop: () -> Unit,
    onOpenApp: () -> Unit,
    onDismiss: () -> Unit,
) {
    // The panel starts the conversation itself, so idle only means "not connected yet".
    val shown = if (state == SessionState.Idle) SessionState.Connecting else state
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            )
            .safeDrawingPadding()
            .padding(16.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Surface(
            // Keeps taps on the panel itself from closing it.
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(Unit) {},
            shape = MaterialTheme.shapes.extraLarge,
            tonalElevation = 3.dp,
            shadowElevation = 8.dp,
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (block == null && shown.isActive) {
                    VoiceWave(moving = shown == SessionState.Speaking)
                }
                Text(
                    text = stringResource(
                        when (block) {
                            AssistantBlock.LOCKED -> R.string.assistant_locked
                            AssistantBlock.NO_MICROPHONE -> R.string.assistant_no_microphone
                            null -> shown.messageRes()
                        },
                    ),
                    style = MaterialTheme.typography.bodyLarge,
                    textAlign = TextAlign.Center,
                )
                when {
                    block == AssistantBlock.NO_MICROPHONE -> Button(onClick = onOpenApp) {
                        Text(stringResource(R.string.assistant_open_app))
                    }
                    block == AssistantBlock.LOCKED || !shown.isActive -> Button(onDismiss) {
                        Text(stringResource(R.string.assistant_close))
                    }
                    else -> Button(onClick = onStop) {
                        Text(stringResource(R.string.session_stop))
                    }
                }
            }
        }
    }
}

/** Shows who is talking, not the real sound level. */
@Composable
private fun VoiceWave(moving: Boolean) {
    val transition = rememberInfiniteTransition(label = "wave")
    Row(
        modifier = Modifier.height(32.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        repeat(WAVE_BARS) { index ->
            val height by transition.animateFloat(
                initialValue = 0.2f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 350 + index * 70),
                    repeatMode = RepeatMode.Reverse,
                ),
                label = "bar",
            )
            Box(
                Modifier
                    .width(6.dp)
                    .fillMaxHeight()
                    .graphicsLayer { scaleY = if (moving) height else 0.2f }
                    .background(MaterialTheme.colorScheme.primary, CircleShape),
            )
        }
    }
}

private const val WAVE_BARS = 5

@Preview
@Composable
private fun AssistantPanelPreview() {
    ShikoraTheme {
        AssistantPanel(SessionState.Speaking, null, onStop = {}, onOpenApp = {}, onDismiss = {})
    }
}
