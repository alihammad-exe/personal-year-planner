package com.agon.app

import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.agon.app.domain.ItemType
import com.agon.app.ui.PlannerViewModel
import com.agon.app.ui.about.AboutScreen
import com.agon.app.ui.about.ArchiveScreen
import com.agon.app.ui.about.DataScreen
import com.agon.app.ui.about.FilesScreen
import com.agon.app.ui.about.GuideScreen
import com.agon.app.ui.calendar.CalendarScreen
import com.agon.app.ui.components.ItemActions
import com.agon.app.ui.components.ItemDialogs
import com.agon.app.ui.edit.EditorScreen
import com.agon.app.ui.edit.Preset
import com.agon.app.ui.plans.DetailScreen
import com.agon.app.ui.plans.PlansScreen
import com.agon.app.ui.plans.WorkspacesScreen
import com.agon.app.ui.progress.ProgressScreen
import com.agon.app.ui.theme.PlannerTheme
import kotlinx.coroutines.flow.MutableStateFlow
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    private val vm by viewModels<PlannerViewModel>()
    private var hiddenAt = 0L

    /** Raised when the app returns after a long pause, so it opens on the calendar again. */
    private val goHome = MutableStateFlow(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        val app = application as PlannerApp
        val dark = app.container.settings.prefs.value.dark
        setTheme(if (dark) R.style.Theme_Planner_Dark else R.style.Theme_Planner)
        // After process death Android would restore the last screen; a launch always starts on the calendar.
        super.onCreate(if (app.shown) savedInstanceState else null)
        app.shown = true
        setContent {
            val prefs by vm.prefs.collectAsStateWithLifecycle()
            LaunchedEffect(prefs.dark) {
                val style = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { prefs.dark }
                enableEdgeToEdge(style, style)
            }
            PlannerTheme(prefs.dark) { PlannerRoot(vm, goHome) }
        }
    }

    override fun onStart() {
        super.onStart()
        vm.refreshToday()
        if (hiddenAt > 0) {
            (application as PlannerApp).container.sync.request()
            if (SystemClock.elapsedRealtime() - hiddenAt > 10 * 60_000) { vm.resetCalendar(); goHome.value++ }
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) hiddenAt = SystemClock.elapsedRealtime()
    }
}

private enum class Tab(val route: String, val label: String, val icon: ImageVector) {
    CALENDAR("calendar", "Calendar", Icons.Outlined.CalendarMonth), PLANS("plans", "Plans", Icons.Outlined.Checklist),
    PROGRESS("progress", "Progress", Icons.Outlined.BarChart), ABOUT("about", "About", Icons.Outlined.Info),
}

private fun NavHostController.openTab(t: Tab) = navigate(t.route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

private fun editRoute(type: ItemType, id: String? = null, p: Preset = Preset()) =
    "edit/${type.name}?id=${id.orEmpty()}&date=${p.date ?: ""}&goal=${p.goalId.orEmpty()}&milestone=${p.milestoneId.orEmpty()}&year=${p.year ?: ""}"

@Composable
fun PlannerRoot(vm: PlannerViewModel, goHome: MutableStateFlow<Int>) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val top = route == null || Tab.entries.any { it.route == route }
    val snackbar = remember { SnackbarHostState() }
    val dialog by vm.dialog.collectAsStateWithLifecycle()
    val plan by vm.plan.collectAsStateWithLifecycle()
    val home by goHome.collectAsStateWithLifecycle()
    // Never interrupts someone who is in the middle of writing.
    LaunchedEffect(home) { if (home > 0 && nav.currentDestination?.route?.startsWith("edit/") != true) nav.popBackStack("calendar", false) }
    LaunchedEffect(Unit) {
        for (m in vm.messages) {
            snackbar.currentSnackbarData?.dismiss()
            if (snackbar.showSnackbar(m.text, m.action, duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) m.onAction()
        }
    }
    val actions = remember(nav) { ItemActions(vm, { nav.navigate("item/${it.id}") }, { nav.navigate(editRoute(it.type, it.id)) }) }
    val add = { t: ItemType, p: Preset -> nav.navigate(editRoute(t, p = p)) }
    val back: () -> Unit = { nav.popBackStack() }

    BoxWithConstraints {
        val rail = maxWidth >= 640.dp
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                if (top && !rail) NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 0.dp) {
                    Tab.entries.forEach { t -> NavigationBarItem(route == t.route, { nav.openTab(t) }, { Icon(t.icon, null) }, label = { Text(t.label) }) }
                }
            },
        ) { pad ->
            Row(Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad)) {
                if (top && rail) NavigationRail(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                    Tab.entries.forEach { t -> NavigationRailItem(route == t.route, { nav.openTab(t) }, { Icon(t.icon, null) }, label = { Text(t.label) }) }
                }
                NavHost(nav, "calendar", Modifier.weight(1f)) {
                    composable("calendar") { CalendarScreen(vm, actions, { nav.navigate("workspaces") }) { t, d -> add(t, Preset(date = d)) } }
                    composable("plans") { PlansScreen(vm, actions, { nav.navigate("workspaces") }, add) }
                    composable("progress") { ProgressScreen(vm, actions) }
                    composable("about") { AboutScreen(vm) { nav.navigate(it) } }
                    composable("item/{id}") { DetailScreen(vm, it.arguments?.getString("id").orEmpty(), actions, back, add) { f -> nav.navigate("files?path=${Uri.encode(f)}") } }
                    composable(
                        "edit/{type}?id={id}&date={date}&goal={goal}&milestone={milestone}&year={year}",
                        listOf("id", "date", "goal", "milestone", "year").map { navArgument(it) { type = NavType.StringType; defaultValue = "" } },
                    ) { e ->
                        fun arg(k: String) = e.arguments?.getString(k)?.ifBlank { null }
                        EditorScreen(vm, ItemType.valueOf(arg("type")!!), arg("id"), Preset(arg("date")?.let(LocalDate::parse), arg("goal"), arg("milestone"), arg("year")?.toInt()), back)
                    }
                    composable("workspaces") { WorkspacesScreen(vm, back) }
                    composable("data") { DataScreen(vm, back) }
                    composable("files?path={path}", listOf(navArgument("path") { type = NavType.StringType; defaultValue = "" })) {
                        FilesScreen(vm, it.arguments?.getString("path").orEmpty(), { p -> nav.navigate("files?path=${Uri.encode(p)}") }, back)
                    }
                    composable("archive") { ArchiveScreen(vm, back) }
                    composable("guide") { GuideScreen(back) }
                }
            }
        }
    }
    ItemDialogs(dialog, plan, vm) { deleted -> if (nav.currentDestination?.route == "item/{id}" && nav.currentBackStackEntry?.arguments?.getString("id") == deleted.id) nav.popBackStack() }
}
