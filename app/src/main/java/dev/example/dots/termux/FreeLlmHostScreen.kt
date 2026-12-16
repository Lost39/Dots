package dev.example.dots.termux

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.provider.Settings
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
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

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.refreshStatus()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun execute(action: ManagedHostAction) {
        when (val result = TermuxCommandLauncher.launch(context, action)) {
            TermuxLaunchResult.Started -> {
                actionMessage = when (action) {
                    ManagedHostAction.Setup -> "Setup opened in Termux. Keep Termux open until installation finishes."
                    ManagedHostAction.Start -> "Start command sent to Termux. Refresh status in a few seconds."
                    ManagedHostAction.Stop -> "Stop command sent to Termux."
                    ManagedHostAction.Logs -> "FreeLLMAPI logs opened in a Termux terminal."
                }
                if (action != ManagedHostAction.Setup) viewModel.refreshStatus()
            }
            TermuxLaunchResult.NotInstalled -> {
                actionMessage = "Install Termux from F-Droid, then try again."
            }
            TermuxLaunchResult.PermissionMissing -> {
                actionMessage = "Allow “Run commands in Termux environment” for Dots in Android app permissions."
            }
            is TermuxLaunchResult.Failed -> actionMessage = result.message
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
                        text = "LOCAL HOST  /  TERMUX",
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
                        Text("RUN IN TERMUX", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        Text("Install the upstream project and dependencies once.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                            onClick = { openTermux(context) { actionMessage = it } },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Text("Open Termux terminal")
                        }
                        OutlinedButton(
                            onClick = { requestAction(ManagedHostAction.Logs) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Text("View server logs in Termux")
                        }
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
                TermuxRequirementsCard(
                    onOpenGuide = {
                        openUrl(context, TERMUX_GUIDE_URL) { actionMessage = it }
                    },
                    onOpenFirdroid = {
                        openUrl(context, TERMUX_FDROID_URL) { actionMessage = it }
                    },
                    onOpenAppSettings = {
                        openAppSettings(context) { actionMessage = it }
                    },
                )
            }
            item {
                AlwaysAllowCard(
                    enabled = state.alwaysAllowManagedActions,
                    onChange = viewModel::setAlwaysAllowManagedActions,
                )
            }
            item {
                Text(
                    "This uses FreeLLMAPI’s experimental community Termux setup. The managed actions only install, start, or stop this fixed project; they do not expose arbitrary shell commands to the agent.",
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
                        ManagedHostAction.Setup -> "Termux will install Node.js, Git, and FreeLLMAPI from the selected public GitHub repository. npm may run dependency install scripts."
                        ManagedHostAction.Start -> "Termux will start FreeLLMAPI from ~/freellmapi and write its output to a local log file."
                        ManagedHostAction.Stop -> "Termux will stop only the process group recorded for ~/freellmapi."
                        ManagedHostAction.Logs -> "Termux will display the last 100 lines of the local FreeLLMAPI log. The output stays in Termux."
                    },
                )
            },
            confirmButton = {
                Button(onClick = {
                    pendingAction = null
                    execute(action)
                }) { Text("Continue in Termux") }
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
                "The server runs in Termux on this phone; Dots opens it through localhost.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun TermuxRequirementsCard(
    onOpenGuide: () -> Unit,
    onOpenFirdroid: () -> Unit,
    onOpenAppSettings: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        shape = RoundedCornerShape(22.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(17.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("TERMUX PERMISSIONS", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            Text("Install Termux from F-Droid (not the outdated Play Store build). In Termux, set allow-external-apps=true in ~/.termux/termux.properties. Then grant Dots “Run commands in Termux environment” from Android app permissions.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Android may suspend Termux in the background. For longer runs, disable its battery optimization; optionally install Termux:API from the same source and use termux-wake-lock.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("“Always allow” here only skips Dots’ extra confirmation for fixed server actions; Android and Termux permissions still apply.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = onOpenGuide) { Text("Open Termux setup guide") }
            TextButton(onClick = onOpenFirdroid) { Text("Get Termux from F-Droid") }
            TextButton(onClick = onOpenAppSettings) { Text("Open Dots app permissions") }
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

private fun openTermux(context: android.content.Context, onMessage: (String) -> Unit) {
    when (val result = TermuxCommandLauncher.openTermux(context)) {
        TermuxLaunchResult.Started -> onMessage("Termux opened.")
        TermuxLaunchResult.NotInstalled -> onMessage("Install Termux from F-Droid, then try again.")
        TermuxLaunchResult.PermissionMissing -> onMessage("Allow Termux access in Android app permissions.")
        is TermuxLaunchResult.Failed -> onMessage(result.message)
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

private fun openAppSettings(context: android.content.Context, onMessage: (String) -> Unit) {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null),
    )
    try {
        context.startActivity(intent)
    } catch (error: ActivityNotFoundException) {
        onMessage(error.message ?: "Android app settings are unavailable.")
    } catch (error: SecurityException) {
        onMessage(error.message ?: "Android blocked opening app settings.")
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
private const val TERMUX_GUIDE_URL =
    "https://github.com/tashfeenahmed/freellmapi/blob/main/docs/en/install/02-android-termux.md"
private const val TERMUX_FDROID_URL = "https://f-droid.org/packages/com.termux/"
