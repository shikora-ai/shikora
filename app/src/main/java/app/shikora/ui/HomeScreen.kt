package app.shikora.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.shikora.BuildConfig
import app.shikora.R
import app.shikora.model.DevSettings
import app.shikora.model.VoiceProvider

@Composable
fun HomeScreen() {
    Scaffold { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.displayMedium,
            )
            Text(
                text = stringResource(R.string.home_tagline),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(R.string.home_memory_note),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
            if (BuildConfig.DEBUG) {
                DevProviderStatus()
            }
        }
    }
}

/** Debug builds only. Reports which providers have keys; never shows a key. */
@Composable
private fun DevProviderStatus() {
    val selected = DevSettings.selectedProvider
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = stringResource(
                R.string.debug_voice_provider,
                stringResource(selected.labelRes),
                DevSettings.modelFor(selected),
            ),
            style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center,
        )
        VoiceProvider.entries.forEach { provider ->
            Text(
                text = stringResource(
                    if (DevSettings.isConfigured(provider)) {
                        R.string.debug_provider_ready
                    } else {
                        R.string.debug_provider_missing
                    },
                    stringResource(provider.labelRes),
                ),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun HomeScreenPreview() {
    ShikoraTheme {
        HomeScreen()
    }
}
