package app.shikora.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.shikora.R
import app.shikora.ShikoraApp
import app.shikora.memory.MemoryFile
import app.shikora.memory.MemoryPath
import app.shikora.memory.MemoryStore
import java.security.GeneralSecurityException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Debug builds only. Shows what is stored on this phone. */
@Composable
fun MemoryDebugScreen(onClose: () -> Unit) {
    val memory = (LocalContext.current.applicationContext as ShikoraApp).memory
    val scope = rememberCoroutineScope()
    var files by remember { mutableStateOf(emptyMap<MemoryPath, MemoryFile>()) }
    var index by remember { mutableStateOf("") }
    var opened by remember { mutableStateOf<MemoryPath?>(null) }

    suspend fun run(action: MemoryStore.() -> Unit) {
        try {
            withContext(Dispatchers.IO) {
                memory.action()
                files = memory.all()
                index = memory.index()
            }
        } catch (e: GeneralSecurityException) {
            index = e.message.orEmpty()
        }
    }

    LaunchedEffect(Unit) { run {} }
    BackHandler(onBack = onClose)
    Scaffold { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.debug_memory_title, files.size),
                style = MaterialTheme.typography.headlineSmall,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onClose) {
                    Text(stringResource(R.string.debug_memory_back))
                }
                OutlinedButton(
                    onClick = {
                        scope.launch { run { EXAMPLES.forEach { (path, file) -> write(path, file) } } }
                    },
                ) {
                    Text(stringResource(R.string.debug_memory_add))
                }
                OutlinedButton(
                    onClick = { scope.launch { run { EXAMPLES.keys.forEach(::delete) } } },
                ) {
                    Text(stringResource(R.string.debug_memory_remove))
                }
            }
            Text(text = index, style = MaterialTheme.typography.bodySmall)
            files.forEach { (path, file) ->
                Card(
                    Modifier
                        .fillMaxWidth()
                        .clickable { opened = path.takeIf { it != opened } },
                ) {
                    Text(
                        text = if (path == opened) file.toMarkdown(path) else path.value,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        }
    }
}

private val EXAMPLES = mapOf(
    MemoryPath.parse("people/example-sam.md") to MemoryFile(
        description = "Sam, an example friend: work and birthday",
        aliases = listOf("Sam", "سام"),
        body = "- Sam is a baker\n- Birthday: 4 May",
    ),
    MemoryPath.parse("topics/example-coffee.md") to MemoryFile(
        description = "Example of a taste: how the user drinks coffee",
        aliases = listOf("coffee"),
        body = "- No sugar\n- Never after 16:00",
    ),
)
