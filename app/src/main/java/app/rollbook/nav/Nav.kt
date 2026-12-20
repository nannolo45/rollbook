package app.rollbook.nav

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.rollbook.AppContainer
import app.rollbook.library.LibraryScreen
import app.rollbook.library.NewRollScreen
import app.rollbook.light.LightScreen
import app.rollbook.meter.MeterScreen
import app.rollbook.roll.RollScreen
import app.rollbook.rollpack.RollPackScreen
import app.rollbook.slate.SlateScreen
import app.rollbook.theme.Engraving
import app.rollbook.theme.LocalPalette

/** The meter registers its log action here while it's on screen; MainActivity calls it on volume-down. */
object VolumeKeys {
    @Volatile var onLog: (() -> Unit)? = null
}

enum class Tab(val route: String, val label: String) {
    METER("meter", "METER"),
    ROLL("roll", "ROLL"),
    LIGHT("light", "LIGHT"),
    LIBRARY("library", "LIBRARY"),
}

object Routes {
    const val NEW_ROLL = "new-roll"
    const val SLATE = "slate/{rollId}"
    const val ROLL_PACK = "roll-pack/{rollId}"
    fun slate(rollId: Long) = "slate/$rollId"
    fun rollPack(rollId: Long) = "roll-pack/$rollId"
}

@Composable
fun RollbookNavHost(container: AppContainer) {
    val nav = rememberNavController()
    val palette = LocalPalette.current
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val tab = Tab.entries.firstOrNull { it.route == route }

    Column(
        Modifier
            .fillMaxSize()
            .background(palette.body)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        NavHost(nav, startDestination = Tab.METER.route, modifier = Modifier.weight(1f)) {
            composable(Tab.METER.route) {
                MeterScreen(container, onOpenRoll = { nav.goToTab(Tab.ROLL) }, onLoadRoll = { nav.navigate(Routes.NEW_ROLL) })
            }
            composable(Tab.ROLL.route) {
                RollScreen(
                    container,
                    onShowSlate = { nav.navigate(Routes.slate(it)) },
                    onRollPack = { nav.navigate(Routes.rollPack(it)) },
                    onLibrary = { nav.goToTab(Tab.LIBRARY) },
                )
            }
            composable(Tab.LIGHT.route) { LightScreen() }
            composable(Tab.LIBRARY.route) {
                LibraryScreen(container, onNewRoll = { nav.navigate(Routes.NEW_ROLL) }, onOpenRoll = { nav.goToTab(Tab.ROLL) })
            }
            composable(Routes.NEW_ROLL) {
                NewRollScreen(
                    container,
                    onCancel = { nav.popBackStack() },
                    onLoaded = { id -> nav.navigate(Routes.slate(id)) { popUpTo(Tab.LIBRARY.route) } },
                )
            }
            composable(Routes.SLATE, arguments = listOf(navArgument("rollId") { type = NavType.LongType })) {
                SlateScreen(container, rollId = it.arguments?.getLong("rollId") ?: 0L, onDone = { nav.goToTab(Tab.METER) })
            }
            composable(Routes.ROLL_PACK, arguments = listOf(navArgument("rollId") { type = NavType.LongType })) {
                RollPackScreen(container, rollId = it.arguments?.getLong("rollId") ?: 0L, onBack = { nav.popBackStack() })
            }
        }
        // The slate is photographed full screen, so it hides the bar; so do New roll and Roll pack, which have their own back.
        if (tab != null) TabBar(selected = tab, onSelect = { nav.goToTab(it) })
    }
}

private fun NavHostController.goToTab(tab: Tab) = navigate(tab.route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

/** Engraved words, not icons: the active tab is white with the red index dot under it, as on the preset ring. */
@Composable
private fun TabBar(selected: Tab, onSelect: (Tab) -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier
            .fillMaxWidth()
            .drawBehind { drawLine(p.rule, Offset(0f, 0f), Offset(size.width, 0f), strokeWidth = 1.dp.toPx()) }
            .padding(top = 10.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        Tab.entries.forEach { tab ->
            val active = tab == selected
            Column(
                Modifier
                    .weight(1f)
                    .clickable(remember { MutableInteractionSource() }, indication = null) { onSelect(tab) }
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(tab.label, style = Engraving.label, color = if (active) p.engraving else p.scale)
                Spacer(Modifier.height(6.dp))
                Box(Modifier.size(5.dp).background(if (active) p.index else p.body, CircleShape))
            }
        }
    }
}
