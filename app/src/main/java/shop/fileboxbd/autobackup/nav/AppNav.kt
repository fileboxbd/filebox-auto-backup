package shop.fileboxbd.autobackup.nav

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import shop.fileboxbd.autobackup.core.theme.BrandRed
import shop.fileboxbd.autobackup.core.theme.LocalFileBoxColors
import shop.fileboxbd.autobackup.core.ui.FbIcons
import shop.fileboxbd.autobackup.feature.home.HomeScreen
import shop.fileboxbd.autobackup.feature.placeholder.ComingSoonScreen
import shop.fileboxbd.autobackup.feature.tgtest.TgTestScreen
import shop.fileboxbd.autobackup.feature.whatsapp.RestoreScreen
import shop.fileboxbd.autobackup.feature.whatsapp.WhatsAppScreen

private data class Tab(val route: String, val label: String, val icon: ImageVector)

// First version menu (section 10): home, files, WhatsApp, papers. Family comes in the second update.
private val tabs = listOf(
    Tab("home", "হোম", FbIcons.Home),
    Tab("files", "ফাইল", FbIcons.Search),
    Tab("whatsapp", "WhatsApp", FbIcons.Chat),
    Tab("papers", "কাগজ", FbIcons.Papers),
)

@Composable
fun AppNav() {
    val nav = rememberNavController()
    val c = LocalFileBoxColors.current
    val entry by nav.currentBackStackEntryAsState()
    val current = entry?.destination?.route
    Scaffold(
        containerColor = c.background,
        bottomBar = {
            NavigationBar(containerColor = c.card) {
                tabs.forEach { tab ->
                    val selected = current == tab.route
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            nav.navigate(tab.route) {
                                popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(tab.icon, contentDescription = null) },
                        label = { Text(tab.label, fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = BrandRed,
                            selectedTextColor = BrandRed,
                            indicatorColor = Color.Transparent,
                            unselectedIconColor = c.textMuted,
                            unselectedTextColor = c.textMuted,
                        ),
                    )
                }
            }
        },
    ) { padding ->
        NavHost(nav, startDestination = "home", modifier = Modifier.padding(padding)) {
            composable("home") { HomeScreen(onTelegramTest = { nav.navigate("tgtest") }, onSettings = { nav.navigate("settings") }) }
            composable("tgtest") { TgTestScreen() }
            composable("settings") { shop.fileboxbd.autobackup.feature.settings.SettingsScreen() }
            composable("files") { ComingSoonScreen("ফাইল", "খোঁজা ও নামানো আসবে ধাপ ৫-এ") }
            composable("whatsapp") { WhatsAppScreen(onRestore = { nav.navigate("restore/${it.pkg}_${it.id}") }) }
            composable("restore/{key}") { RestoreScreen(onDone = { nav.popBackStack() }) }
            composable("papers") { ComingSoonScreen("জরুরি কাগজ", "আসবে ধাপ ৬-এ") }
        }
    }
}
