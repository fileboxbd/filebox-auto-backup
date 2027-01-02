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
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import shop.fileboxbd.autobackup.core.theme.BrandRed
import shop.fileboxbd.autobackup.core.theme.LocalFileBoxColors
import shop.fileboxbd.autobackup.core.ui.FbIcons
import shop.fileboxbd.autobackup.feature.files.FilesScreen
import shop.fileboxbd.autobackup.feature.freespace.FreeSpaceScreen
import shop.fileboxbd.autobackup.feature.home.HomeScreen
import shop.fileboxbd.autobackup.feature.newphone.NewPhoneScreen
import shop.fileboxbd.autobackup.feature.onboarding.FolderPickScreen
import shop.fileboxbd.autobackup.feature.papers.PapersScreen
import shop.fileboxbd.autobackup.feature.proof.ProofScreen
import shop.fileboxbd.autobackup.feature.settings.SettingsScreen
import shop.fileboxbd.autobackup.feature.tgtest.TgTestScreen
import shop.fileboxbd.autobackup.feature.transfers.TransfersScreen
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

/** A tab always opens its own first page; home always goes back to home (owner, 30 Dec). */
private fun NavHostController.tab(route: String) = navigate(route) {
    popUpTo(graph.findStartDestination().id)
    launchSingleTop = true
}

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
                    val selected = current?.substringBefore('?') == tab.route
                    NavigationBarItem(
                        selected = selected,
                        onClick = { nav.tab(tab.route) },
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
            composable("home") {
                HomeScreen(
                    onTelegramTest = { nav.navigate("tgtest") },
                    onSettings = { nav.navigate("settings") },
                    onProof = { nav.navigate("proof") },
                    onFreeSpace = { nav.navigate("freespace") },
                    onTransfers = { nav.navigate("transfers") },
                    onFiles = { src -> if (src == null) nav.tab("files") else nav.navigate("files?src=$src") { popUpTo("home"); launchSingleTop = true } },
                    onNewPhone = { nav.navigate("newphone") },
                )
            }
            composable("newphone") {
                NewPhoneScreen(onWhatsApp = { nav.tab("whatsapp") }, onPapers = { nav.tab("papers") }, onNext = { nav.tab("home") })
            }
            composable("tgtest") { TgTestScreen() }
            composable("settings") {
                SettingsScreen(
                    onBack = { nav.popBackStack() }, onFolders = { nav.navigate("folders") },
                    onTelegramTest = { nav.navigate("tgtest") }, onFreeSpace = { nav.navigate("freespace") },
                )
            }
            composable("folders") { FolderPickScreen(onNext = null, onBack = { nav.popBackStack() }) }
            composable("transfers") { TransfersScreen(onBack = { nav.popBackStack() }) }
            composable("proof") { ProofScreen(onBack = { nav.popBackStack() }, onSettings = { nav.navigate("settings") }) }
            composable("freespace") { FreeSpaceScreen(onBack = { nav.popBackStack() }, onSettings = { nav.navigate("settings") }) }
            composable(
                "files?src={src}",
                arguments = listOf(androidx.navigation.navArgument("src") { nullable = true; defaultValue = null }),
            ) { e -> FilesScreen(startSource = e.arguments?.getString("src"), onChats = { nav.tab("whatsapp") }) }
            composable("whatsapp") {
                WhatsAppScreen(onRestore = { nav.navigate("restore/${it.pkg}_${it.id}") }, onPapers = { nav.tab("papers") })
            }
            composable("restore/{key}") { RestoreScreen(onDone = { nav.popBackStack() }) }
            composable("papers") { PapersScreen() }
        }
    }
}
