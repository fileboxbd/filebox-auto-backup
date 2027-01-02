package shop.fileboxbd.autobackup.nav

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import shop.fileboxbd.autobackup.core.crypto.LockState
import shop.fileboxbd.autobackup.core.theme.LocalFileBoxColors
import shop.fileboxbd.autobackup.core.theme.NightPages
import shop.fileboxbd.autobackup.core.ui.activity
import androidx.compose.runtime.LaunchedEffect
import shop.fileboxbd.autobackup.core.ui.Bold
import shop.fileboxbd.autobackup.core.ui.FbIcons
import shop.fileboxbd.autobackup.core.ui.Semi
import shop.fileboxbd.autobackup.core.ui.T
import shop.fileboxbd.autobackup.feature.center.BackupEditScreen
import shop.fileboxbd.autobackup.feature.center.CenterScreen
import shop.fileboxbd.autobackup.feature.files.*
import shop.fileboxbd.autobackup.feature.gallery.GalleryScreen
import shop.fileboxbd.autobackup.feature.gallery.PlayerScreen
import shop.fileboxbd.autobackup.feature.gallery.ViewerScreen
import shop.fileboxbd.autobackup.feature.home.HomeScreen
import shop.fileboxbd.autobackup.feature.more.DevicesScreen
import shop.fileboxbd.autobackup.feature.more.MoreScreen
import shop.fileboxbd.autobackup.feature.newphone.NewPhoneScreen
import shop.fileboxbd.autobackup.feature.phone.AppsScreen
import shop.fileboxbd.autobackup.feature.phone.BinScreen
import shop.fileboxbd.autobackup.feature.phone.OptimizeScreen
import shop.fileboxbd.autobackup.feature.phone.StorageScreen
import shop.fileboxbd.autobackup.feature.proof.ProofScreen
import shop.fileboxbd.autobackup.feature.settings.SettingsScreen
import shop.fileboxbd.autobackup.feature.start.SetupScreen
import shop.fileboxbd.autobackup.feature.transfers.TransfersScreen
import shop.fileboxbd.autobackup.feature.vault.VaultScreen
import shop.fileboxbd.autobackup.feature.whatsapp.RestoreScreen
import shop.fileboxbd.autobackup.feature.whatsapp.WhatsAppScreen

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("home", "হোম", FbIcons.Home),
    Tab("gallery", "গ্যালারি", FbIcons.Image),
    Tab("whatsapp", "WhatsApp", FbIcons.Chat),
    Tab("files", "ফাইল", FbIcons.Folder),
    Tab("more", "আরও", FbIcons.Grid),
)

/** Pages that use the whole screen. */
private val bare = setOf("viewer", "player", "vault", "setup")

private fun base(route: String?) = route?.substringBefore('?')

/** A tab always opens its own first page. */
private fun NavHostController.tab(route: String) = navigate(route) {
    popUpTo(graph.findStartDestination().id)
    launchSingleTop = true
}

@Composable
fun AppNav() {
    val nav = rememberNavController()
    val c = LocalFileBoxColors.current
    val entry by nav.currentBackStackEntryAsState()
    val current = base(entry?.destination?.route)
    val shelf = hiltViewModel<FilesViewModel>().shelf
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) { shelf.upload(uris); nav.tab("files") }
    }
    val go: (String) -> Unit = { r ->
        when {
            r == "upload" -> { LockState.expectReturn(); picker.launch(arrayOf("*/*")) }
            tabs.any { it.route == r } -> nav.tab(r)
            else -> nav.navigate(r) { launchSingleTop = true }
        }
    }
    val back: () -> Unit = { nav.popBackStack() }
    val act = activity()
    val darkBar = NightPages.on || c.dark
    LaunchedEffect(act, darkBar) { act?.window?.let { w -> androidx.core.view.WindowCompat.getInsetsController(w, w.decorView).run { isAppearanceLightStatusBars = !darkBar; isAppearanceLightNavigationBars = !darkBar } } }
    Column(Modifier.fillMaxSize().background(if (NightPages.on) Color(0xFF101114) else c.background)) {
        Box(Modifier.weight(1f).fillMaxWidth().statusBarsPadding().padding(bottom = if (current in bare) WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() else 0.dp).imePadding()) {
            NavHost(nav, startDestination = "home") {
                composable("home") { HomeScreen(go) }
                page("gallery?f={f}", "f") { GalleryScreen(it.num("f"), go) }
                page("files?f={f}", "f") { FilesScreen(it.num("f"), go) }
                page("folder?id={id}", "id") { FolderScreen(it.text("id") ?: "", go, back) }
                page("newfolder?id={id}", "id") { NewFolderScreen(it.text("id"), back) }
                composable("viewer") { ViewerScreen(back) }
                composable("player") { PlayerScreen(back) }
                composable("doc") { DocScreen(back) }
                composable("linked") { LinkedScreen(go, back) }
                page("chat?id={id}&title={title}", "id", "title") { ChatFilesScreen(back) }
                composable("whatsapp") { WhatsAppScreen(go) }
                page("restore?key={key}", "key") { RestoreScreen(back) }
                composable("newphone") { NewPhoneScreen(go, back) }
                composable("setup") { SetupScreen(onDone = back) }
                composable("center") { CenterScreen(go, back) }
                page("backup?id={id}", "id") { BackupEditScreen(back) }
                composable("transfers") { TransfersScreen(back) }
                composable("vault") { VaultScreen(back) }
                composable("bin") { BinScreen(back) }
                composable("storage") { StorageScreen(go, back) }
                composable("optimize") { OptimizeScreen(back) }
                composable("apps") { AppsScreen(back) }
                composable("proof") { ProofScreen(back) }
                composable("more") { MoreScreen(go) }
                composable("devices") { DevicesScreen(back) }
                composable("settings") { SettingsScreen(back) }
            }
        }
        if (current !in bare) Menu(current) { nav.tab(it) }
    }
}

private fun NavGraphBuilder.page(route: String, vararg args: String, content: @Composable (NavBackStackEntry) -> Unit) =
    composable(route, arguments = args.map { navArgument(it) { nullable = true; defaultValue = null } }) { content(it) }

private fun NavBackStackEntry.text(k: String) = arguments?.getString(k)
private fun NavBackStackEntry.num(k: String) = text(k)?.toIntOrNull() ?: 0

/** Which tab a page belongs to, so the menu always shows where the person is. */
private fun tabOf(page: String?) = when (page) {
    "home", "transfers", "newphone" -> "home"
    "gallery" -> "gallery"
    "whatsapp", "restore" -> "whatsapp"
    "files", "folder", "newfolder", "doc", "linked", "chat" -> "files"
    else -> "more"
}

@Composable
private fun Menu(current: String?, onTab: (String) -> Unit) {
    val c = LocalFileBoxColors.current
    Row(Modifier.fillMaxWidth().background(c.card).navigationBarsPadding().padding(horizontal = 6.dp)) {
        tabs.forEach { t ->
            val on = tabOf(current) == t.route
            val tint = if (on) c.red else c.textMuted
            Column(
                Modifier.weight(1f).clickable(role = Role.Tab) { onTab(t.route) }.semantics { selected = on }.padding(bottom = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Box(Modifier.padding(bottom = 6.dp).size(34.dp, 4.dp).clip(RoundedCornerShape(bottomStart = 4.dp, bottomEnd = 4.dp)).background(if (on) c.red else Color.Transparent))
                Icon(t.icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
                T(t.label, 12, if (on) Bold else Semi, tint, lines = 1)
            }
        }
    }
}
