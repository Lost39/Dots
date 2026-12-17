package dev.example.dots.termux

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import dev.example.dots.ui.Glyph
import dev.example.dots.ui.IconGlyph

@Composable
fun FreeLlmHostScreen(
    viewModel: FreeLlmHostViewModel,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var pendingAction by remember { mutableStateOf<ManagedHostAction?>(null) }
    var actionMessage by remember { mutableStateOf<String?>(null) }
    var terminalCommand by remember { mutableStateOf("") }
    var selectedLog by remember { mutableStateOf("embedded-runtime.log") }
    var logText by remember { mutableStateOf("No output yet.") }

    LaunchedEffect(selectedLog) {
        while (true) {
            logText = withContext(Dispatchers.IO) {
                EmbeddedRuntimeService.readLogs(File(context.filesDir, selectedLog))
            }
            delay(1_000)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.refreshStatus()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun execute(action: ManagedHostAction) {
        if (action == ManagedHostAction.Logs) {
            selectedLog = "freellmapi-server.log"
            return
        }
        try {
            EmbeddedRuntimeService.launch(context, action)
            selectedLog = "embedded-runtime.log"
            actionMessage = when (action) {
                ManagedHostAction.Setup -> "Runtime setup started. You can follow its progress below."
                ManagedHostAction.Start -> "FreeLLMAPI start requested."
                ManagedHostAction.Stop -> "FreeLLMAPI stop requested."
                ManagedHostAction.Logs -> "Showing server logs."
            }
            if (action != ManagedHostAction.Setup) viewModel.refreshStatus()
        } catch (error: Exception) {
            actionMessage = error.message ?: "Android could not start the embedded runtime."
        }
    }

    fun requestAction(action: ManagedHostAction) {
        if (state.alwaysAllowManagedActions) {
            execute(action)
        } else {
            pendingAction = action
        }
    }

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
    ) { insets ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(insets),
            contentPadding = PaddingValues(start = 22.dp, top = 24.dp, end = 22.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "LOCAL HOST  /  EMBEDDED LINUX",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                    )
                    Text("FreeLLMAPI", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Run your own API gateway on this phone, then open its dashboard in your browser.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            item {
                HostStatusCard(status = state.status, onRefresh = viewModel::refreshStatus)
            }
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    shape = RoundedCornerShape(22.dp),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(17.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("BUILT-IN LINUX", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        Text("Dots downloads its private Linux runtime on first setup. No separate terminal app or permission is needed.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Button(
                            onClick = { requestAction(ManagedHostAction.Setup) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(15.dp),
                        ) {
                            IconGlyph(Glyph.Terminal, iconSize = 19.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("Set up FreeLLMAPI")
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                            OutlinedButton(
                                onClick = { requestAction(ManagedHostAction.Start) },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp),
                            ) { Text("Start") }
                            OutlinedButton(
                                onClick = { requestAction(ManagedHostAction.Stop) },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(14.dp),
                            ) { Text("Stop") }
                        }
                        OutlinedButton(
                            onClick = { requestAction(ManagedHostAction.Logs) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Text("View server logs")
                        }
                    }
                }
            }
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    shape = RoundedCornerShape(22.dp),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(17.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("EMBEDDED TERMINAL", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        Text("Commands run in the managed Debian environment. Review and tap Run for each command.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        OutlinedTextField(
                            value = terminalCommand,
                            onValueChange = { terminalCommand = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Debian shell command") },
                            singleLine = true,
                        )
                        Button(
                            onClick = {
                                try {
                                    EmbeddedRuntimeService.runTerminalCommand(context, terminalCommand)
                                    selectedLog = "terminal.log"
                                    actionMessage = "Terminal command started."
                                } catch (error: Exception) {
                                    actionMessage = error.message ?: "Android could not start the terminal."
                                }
                            },
                            enabled = terminalCommand.isNotBlank(),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                        ) { Text("Run command") }
                    }
                }
            }
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    shape = RoundedCornerShape(22.dp),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(17.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("RUNTIME OUTPUT", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TextButton(onClick = { selectedLog = "embedded-runtime.log" }) { Text("Setup") }
                            TextButton(onClick = { selectedLog = "freellmapi-server.log" }) { Text("Server") }
                            TextButton(onClick = { selectedLog = "terminal.log" }) { Text("Terminal") }
                        }
                        Text(
                            logText,
                            modifier = Modifier.fillMaxWidth().height(180.dp).background(
                                MaterialTheme.colorScheme.surfaceContainer,
                                RoundedCornerShape(12.dp),
                            ).padding(12.dp),
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
            actionMessage?.let { message ->
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                }
            }
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    shape = RoundedCornerShape(22.dp),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(17.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text("OPEN ON THIS PHONE", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        EndpointRow(
                            label = "Dashboard",
                            value = DASHBOARD_URL,
                            onCopy = { copyToClipboard(context, DASHBOARD_URL) { actionMessage = it } },
                        )
                        EndpointRow(
                            label = "OpenAI-compatible API",
                            value = API_BASE_URL,
                            onCopy = { copyToClipboard(context, API_BASE_URL) { actionMessage = it } },
                        )
                        Button(
                            onClick = { openUrl(context, DASHBOARD_URL) { actionMessage = it } },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(15.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        ) {
                            Text("Open dashboard in browser", color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            item {
                SetupGuideCard(onOpenSettings = onOpenSettings)
            }
            item {
                AlwaysAllowCard(
                    enabled = state.alwaysAllowManagedActions,
                    onChange = viewModel::setAlwaysAllowManagedActions,
                )
            }
            item {
                Text(
                    "The server and terminal run inside Dots' private Debian environment. Server controls are fixed actions; terminal commands require your direct input and tap.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 2.dp),
                )
            }
        }
    }

    pendingAction?.let { action ->
        AlertDialog(
            onDismissRequest = { pendingAction = null },
            title = { Text(action.label) },
            text = {
                Text(
                    when (action) {
                        ManagedHostAction.Setup -> "Dots will download its verified embedded runtime, install Debian packages, clone FreeLLMAPI, and install its dependencies. npm may run dependency install scripts."
                        ManagedHostAction.Start -> "Dots will start FreeLLMAPI inside its managed Debian environment."
                        ManagedHostAction.Stop -> "Dots will stop the FreeLLMAPI process started by this app."
                        ManagedHostAction.Logs -> "Dots will show the local FreeLLMAPI log."
                    },
                )
            },
            confirmButton = {
                Button(onClick = {
                    pendingAction = null
                    execute(action)
                }) { Text("Continue in Dots") }
            },
            dismissButton = { TextButton(onClick = { pendingAction = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun HostStatusCard(
    status: LocalHostStatus,
    onRefresh: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = RoundedCornerShape(22.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val isRunning = status == LocalHostStatus.Running
            Surface(
                modifier = Modifier.size(42.dp),
                shape = CircleShape,
                color = (if (isRunning) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh).copy(alpha = 0.18f),
            ) {
                IconGlyph(
                    if (isRunning) Glyph.Check else Glyph.Terminal,
                    modifier = Modifier.padding(11.dp),
                    tint = if (isRunning) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    iconSize = 20.dp,
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    when (status) {
                        LocalHostStatus.Checking -> "Checking local server…"
                        LocalHostStatus.Running -> "API is running"
                        is LocalHostStatus.Offline -> "API is offline"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    when (status) {
                        LocalHostStatus.Checking -> "127.0.0.1:3001"
                        LocalHostStatus.Running -> "Ready at 127.0.0.1:3001"
                        is LocalHostStatus.Offline -> status.detail
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TextButton(onClick = onRefresh) { Text("Refresh") }
        }
    }
}

@Composable
private fun EndpointRow(
    label: String,
    value: String,
    onCopy: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        }
        TextButton(onClick = onCopy) {
            IconGlyph(Glyph.Copy, tint = MaterialTheme.colorScheme.primary, iconSize = 17.dp)
            Spacer(Modifier.width(5.dp))
            Text("Copy")
        }
    }
}

@Composable
private fun SetupGuideCard(onOpenSettings: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = RoundedCornerShape(22.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(17.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Text("CONNECT IT TO DOTS", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            Text("1. Open the dashboard and create your local account.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("2. Add provider keys there and copy the Unified API key.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("3. In Provider Profiles, use the API URL above, that key, and a model name from the dashboard.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = onOpenSettings) { Text("Open provider settings") }
            Text(
                "The server runs in Dots' embedded Debian environment; Dots opens it through localhost.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun AlwaysAllowCard(
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(20.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Always allow managed actions", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text("Skip the extra confirmation for these fixed FreeLLMAPI actions. Buttons still require your tap.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = enabled, onCheckedChange = onChange)
        }
    }
}

private fun openUrl(context: android.content.Context, url: String, onMessage: (String) -> Unit) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (error: ActivityNotFoundException) {
        onMessage(error.message ?: "No browser is available.")
    } catch (error: SecurityException) {
        onMessage(error.message ?: "Android blocked opening the browser.")
    }
}

private fun copyToClipboard(
    context: android.content.Context,
    value: String,
    onMessage: (String) -> Unit,
) {
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    clipboard.setPrimaryClip(ClipData.newPlainText("FreeLLMAPI endpoint", value))
    onMessage("Copied $value")
}

private const val DASHBOARD_URL = "http://127.0.0.1:5173"
private const val API_BASE_URL = "http://127.0.0.1:3001/v1"
