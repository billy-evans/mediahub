package local.mediahub.mobile.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SettingsRemote
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import local.mediahub.mobile.ui.screens.*
import local.mediahub.mobile.ui.theme.MediaHubColors

private enum class BottomTab(val label: String, val icon: ImageVector) {
    Home("Home", Icons.Filled.Home),
    Search("Search", Icons.Filled.Search),
    MyList("List", Icons.Filled.Bookmark),
    Remote("Remote", Icons.Filled.SettingsRemote),
    Inbox("Inbox", Icons.Filled.Inbox),
    Settings("Settings", Icons.Filled.Settings)
}

@Composable
fun MobileAppRoot(vm: MobileViewModel) {
    var selectedTab by remember { mutableStateOf(BottomTab.Home) }

    BackHandler(enabled = vm.screen is MobileScreen.Detail || vm.screen is MobileScreen.Player) {
        vm.navigateBack()
    }

    when (val current = vm.screen) {
        MobileScreen.Boot -> Box(
            Modifier.fillMaxSize().background(MediaHubColors.Background),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(color = MediaHubColors.Accent)
        }
        MobileScreen.SetupAuth -> SetupAuthScreen(vm)
        is MobileScreen.Detail -> DetailScreen(vm, current.item)
        is MobileScreen.Player -> PlayerScreen(vm, current.launch)
        MobileScreen.MainTabs -> Scaffold(
            containerColor = MediaHubColors.Background,
            bottomBar = {
                NavigationBar(containerColor = MediaHubColors.Surface, tonalElevation = 0.dp) {
                    BottomTab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = selectedTab == tab,
                            onClick = { selectedTab = tab },
                            icon = { Icon(tab.icon, tab.label) },
                            label = {
                                Text(
                                    tab.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MediaHubColors.Accent,
                                selectedTextColor = MediaHubColors.Accent,
                                indicatorColor = MediaHubColors.Accent.copy(alpha = 0.14f),
                                unselectedIconColor = MediaHubColors.TextDim,
                                unselectedTextColor = MediaHubColors.TextDim
                            )
                        )
                    }
                }
            }
        ) { pad ->
            Box(Modifier.fillMaxSize().padding(pad)) {
                when (selectedTab) {
                    BottomTab.Home -> HomeScreen(vm)
                    BottomTab.Search -> SearchScreen(vm)
                    BottomTab.MyList -> MyListScreen(vm)
                    BottomTab.Remote -> RemoteScreen(vm)
                    BottomTab.Inbox -> InboxScreen(vm)
                    BottomTab.Settings -> SettingsScreen(vm)
                }
            }
        }
    }
}
