package dev.example.dots

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import dev.example.dots.mcp.McpScreen
import dev.example.dots.mcp.McpViewModel
import dev.example.dots.settings.SettingsScreen
import dev.example.dots.settings.SettingsViewModel
import dev.example.dots.termux.FreeLlmHostScreen
import dev.example.dots.termux.FreeLlmHostViewModel
import dev.example.dots.ui.ChatScreen
import dev.example.dots.ui.ChatViewModel
import dev.example.dots.ui.ConversationsScreen
import dev.example.dots.ui.Glyph
import dev.example.dots.ui.IconGlyph
import dev.example.dots.ui.DotsTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            DotsTheme {
                DotsRoot()
            }
        }
    }
}

private enum class TopLevelDestination(
    val route: String,
    val label: String,
    val icon: Glyph,
) {
    Chat("chat", "Chat", Glyph.Chat),
    Host("host", "Host", Glyph.Terminal),
    Mcp("mcp", "MCP", Glyph.Mcp),
    Settings("settings", "Settings", Glyph.Settings),
}

private const val ROUTE_CONVERSATIONS = "conversations"

@Composable
private fun DotsRoot() {
    val app = LocalContext.current.applicationContext as DotsApp
    val chatViewModel: ChatViewModel = viewModel(
        factory = ChatViewModel.Factory(
            app.settingsRepository,
            app.chatRepository,
            app.llmProvider,
        ),
    )
    val settingsViewModel: SettingsViewModel = viewModel(
        factory = SettingsViewModel.Factory(app.settingsRepository, app.llmProvider),
    )
    val mcpViewModel: McpViewModel = viewModel(
        factory = McpViewModel.Factory(app.mcpRepository, app.mcpClient),
    )
    val freeLlmHostViewModel: FreeLlmHostViewModel = viewModel(
        factory = FreeLlmHostViewModel.Factory(
            app.freeLlmHostRepository,
            app.apiHttpClient,
        ),
    )

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    val navigateTopLevel: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    Scaffold(
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surface,
                tonalElevation = 0.dp,
            ) {
                TopLevelDestination.entries.forEach { destination ->
                    val selected = currentRoute == destination.route ||
                        (destination == TopLevelDestination.Chat && currentRoute == ROUTE_CONVERSATIONS)
                    NavigationBarItem(
                        selected = selected,
                        onClick = { navigateTopLevel(destination.route) },
                        icon = {
                            IconGlyph(
                                destination.icon,
                                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        label = { Text(destination.label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.primary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                    )
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = TopLevelDestination.Chat.route,
            modifier = Modifier.padding(innerPadding),
        ) {
            composable(TopLevelDestination.Chat.route) {
                ChatScreen(
                    viewModel = chatViewModel,
                    onOpenConversations = { navController.navigate(ROUTE_CONVERSATIONS) },
                    onOpenSettings = { navigateTopLevel(TopLevelDestination.Settings.route) },
                )
            }
            composable(ROUTE_CONVERSATIONS) {
                val chatState by chatViewModel.uiState.collectAsStateWithLifecycle()
                ConversationsScreen(
                    conversations = chatState.conversations,
                    currentConversationId = chatState.currentConversation?.id,
                    onSelectConversation = { id ->
                        chatViewModel.selectConversation(id)
                        navController.popBackStack()
                    },
                    onNewChat = {
                        chatViewModel.startNewChat()
                        navController.popBackStack()
                    },
                    onDeleteConversation = { id ->
                        chatViewModel.deleteConversation(id)
                    },
                    onBack = { navController.popBackStack() },
                )
            }
            composable(TopLevelDestination.Settings.route) {
                SettingsScreen(viewModel = settingsViewModel)
            }
            composable(TopLevelDestination.Mcp.route) {
                McpScreen(viewModel = mcpViewModel)
            }
            composable(TopLevelDestination.Host.route) {
                FreeLlmHostScreen(
                    viewModel = freeLlmHostViewModel,
                    onOpenSettings = { navigateTopLevel(TopLevelDestination.Settings.route) },
                )
            }
        }
    }
}
