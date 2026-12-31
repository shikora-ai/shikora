package app.shikora.ui

import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.shikora.R

/** Explains the assistant role and leads to the phone setting where the user turns it on. */
@Composable
fun AssistantSetup() {
    val context = LocalContext.current
    var isAssistant by remember { mutableStateOf(context.isAssistant()) }
    // The user comes back here from the phone settings.
    LifecycleResumeEffect(Unit) {
        isAssistant = context.isAssistant()
        onPauseOrDispose {}
    }
    Card(Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(
                    if (isAssistant) R.string.assistant_on_title else R.string.assistant_off_title,
                ),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = stringResource(
                    if (isAssistant) R.string.assistant_on_text else R.string.assistant_off_text,
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
            if (!isAssistant) {
                OutlinedButton(onClick = { context.openAssistantSettings() }) {
                    Text(stringResource(R.string.assistant_open_settings))
                }
            }
        }
    }
}

private fun Context.isAssistant(): Boolean =
    getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_ASSISTANT)

/** Android does not let apps ask for this role with a dialog; the user picks it in settings. */
private fun Context.openAssistantSettings() {
    val screens = listOf(
        Settings.ACTION_VOICE_INPUT_SETTINGS,
        Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS,
        Settings.ACTION_SETTINGS,
    )
    for (screen in screens) {
        try {
            startActivity(Intent(screen))
            return
        } catch (_: ActivityNotFoundException) {
            // Some phones leave a screen out; try the next one.
        }
    }
}
