package dev.example.dots

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import dev.example.dots.settings.SettingsScreen
import dev.example.dots.settings.SettingsViewModel
import dev.example.dots.ui.ChatScreen
import dev.example.dots.ui.ChatViewModel
import dev.example.dots.ui.ConversationsScreen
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
    val icon: ImageVector,
) {
    Chat("chat", "Chat", Icons.Outlined.ChatBubbleOutline),
    Settings("settings", "Settings", Icons.Outlined.Settings),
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
            NavigationBar {
                TopLevelDestination.entries.forEach { destination ->
                    val selected = currentRoute == destination.route ||
                        (destination == TopLevelDestination.Chat && currentRoute == ROUTE_CONVERSATIONS)
                    NavigationBarItem(
                        selected = selected,
                        onClick = { navigateTopLevel(destination.route) },
                        icon = { Icon(destination.icon, contentDescription = destination.label) },
                        label = { Text(destination.label) },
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
        }
    }
}
