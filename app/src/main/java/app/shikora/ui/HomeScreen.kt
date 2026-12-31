package app.shikora.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import app.shikora.BuildConfig
import app.shikora.R
import app.shikora.model.DevSettings
import app.shikora.model.LiveError
import app.shikora.model.VoiceProvider
import app.shikora.voice.SessionState
import app.shikora.voice.VoiceSettings

@Composable
fun HomeScreen(viewModel: HomeViewModel) {
    var showMemory by rememberSaveable { mutableStateOf(false) }
    if (BuildConfig.DEBUG && showMemory) {
        MemoryDebugScreen(onClose = { showMemory = false })
        return
    }

    val state by viewModel.sessionState.collectAsState()
    val context = LocalContext.current
    var microphoneDenied by rememberSaveable { mutableStateOf(false) }
    fun isGranted(permission: String) =
        context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    val askForPermissions = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        // Notifications are optional: without them only the notification's stop button is missing.
        microphoneDenied = !isGranted(Manifest.permission.RECORD_AUDIO)
        if (!microphoneDenied) viewModel.startSession()
    }

    HomeContent(
        state = state,
        microphoneDenied = microphoneDenied,
        settings = viewModel.settings,
        onSettingsChange = viewModel::updateSettings,
        onStart = {
            val missing = SESSION_PERMISSIONS.filterNot(::isGranted)
            if (missing.isEmpty()) {
                microphoneDenied = false
                viewModel.startSession()
            } else {
                askForPermissions.launch(missing.toTypedArray())
            }
        },
        onStop = viewModel::stopSession,
        onShowMemory = { showMemory = true },
    )
}

private val SESSION_PERMISSIONS = buildList {
    add(Manifest.permission.RECORD_AUDIO)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        add(Manifest.permission.POST_NOTIFICATIONS)
    }
}

@Composable
private fun HomeContent(
    state: SessionState,
    microphoneDenied: Boolean,
    settings: VoiceSettings,
    onSettingsChange: (VoiceSettings) -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onShowMemory: () -> Unit,
) {
    Scaffold { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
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
            Button(onClick = if (state.isActive) onStop else onStart) {
                Text(
                    stringResource(
                        if (state.isActive) R.string.session_stop else R.string.session_start,
                    ),
                )
            }
            Text(
                text = stringResource(
                    if (microphoneDenied) R.string.error_microphone_denied else state.messageRes(),
                ),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                color = if (microphoneDenied || state is SessionState.Failed) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
            VoiceSettingsForm(
                settings = settings,
                // The provider reads these once, when the conversation starts.
                enabled = !state.isActive,
                onChange = onSettingsChange,
            )
            if (BuildConfig.DEBUG) {
                DevProviderPicker(
                    selected = settings.provider,
                    enabled = !state.isActive,
                    onSelect = { onSettingsChange(settings.copy(provider = it)) },
                )
                OutlinedButton(onClick = onShowMemory) {
                    Text(stringResource(R.string.debug_memory_open))
                }
            }
            AssistantSetup()
        }
    }
}

@StringRes
fun SessionState.messageRes(): Int = when (this) {
    SessionState.Idle -> R.string.session_idle
    SessionState.Connecting -> R.string.session_connecting
    SessionState.Listening -> R.string.session_listening
    SessionState.Speaking -> R.string.session_speaking
    is SessionState.Failed -> when (error) {
        LiveError.NOT_CONFIGURED -> R.string.error_not_configured
        LiveError.BAD_KEY -> R.string.error_bad_key
        LiveError.MODEL_NOT_FOUND -> R.string.error_model_not_found
        LiveError.QUOTA -> R.string.error_quota
        LiveError.NETWORK -> R.string.error_network
        LiveError.PROVIDER -> R.string.error_provider
        LiveError.AUDIO -> R.string.error_audio
    }
}

@Composable
private fun VoiceSettingsForm(
    settings: VoiceSettings,
    enabled: Boolean,
    onChange: (VoiceSettings) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = settings.language,
            onValueChange = { onChange(settings.copy(language = it)) },
            label = { Text(stringResource(R.string.settings_language)) },
            singleLine = true,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = settings.dialect,
            onValueChange = { onChange(settings.copy(dialect = it)) },
            label = { Text(stringResource(R.string.settings_dialect)) },
            singleLine = true,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = stringResource(R.string.settings_voice),
            style = MaterialTheme.typography.labelLarge,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            settings.provider.voices.forEach { voice ->
                FilterChip(
                    selected = voice == settings.provider.voiceOrDefault(settings.voice),
                    onClick = { onChange(settings.copy(voice = voice)) },
                    label = { Text(voice) },
                    enabled = enabled,
                )
            }
        }
    }
}

/** Debug builds only, until task 1.9. Switches provider and reports which ones have keys; never shows a key. */
@Composable
private fun DevProviderPicker(
    selected: VoiceProvider,
    enabled: Boolean,
    onSelect: (VoiceProvider) -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = stringResource(R.string.debug_voice_model, DevSettings.modelFor(selected)),
            style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            VoiceProvider.entries.forEach { provider ->
                val label = stringResource(provider.labelRes)
                FilterChip(
                    selected = provider == selected,
                    onClick = { onSelect(provider) },
                    enabled = enabled,
                    label = {
                        Text(
                            if (DevSettings.isConfigured(provider)) {
                                label
                            } else {
                                stringResource(R.string.debug_provider_no_key, label)
                            },
                        )
                    },
                )
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun HomeScreenPreview() {
    ShikoraTheme {
        HomeContent(
            state = SessionState.Idle,
            microphoneDenied = false,
            settings = VoiceSettings(VoiceProvider.DEFAULT, "English", dialect = "", voice = ""),
            onSettingsChange = {},
            onStart = {},
            onStop = {},
            onShowMemory = {},
        )
    }
}
