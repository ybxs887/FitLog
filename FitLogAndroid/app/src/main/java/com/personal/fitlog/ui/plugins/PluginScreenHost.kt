package com.personal.fitlog.ui.plugins

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.ViewCompat
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.personal.fitlog.FitApplication
import com.personal.fitlog.model.AppState
import com.personal.fitlog.model.PluginPackage
import com.personal.fitlog.ui.theme.LocalFitPalette

/**
 * V2.19.x: single source of truth for "which installed plugins have their own runnable UI and how to open them".
 *
 * Why this exists: full-screen plugin screens (cycle tracker, habit tracker, interval timer, recipe pack, recovery
 * pack, SDUI screens) used to be launchable only from inside PluginMarketScreen's installed list, and Toolbox only
 * listed `calculator` plugins. Installed functional plugins therefore had no visible entry after leaving the market.
 * Now Toolbox ("工具与插件"), the "已装功能插件" strip on 我的 (via overlay route "plugin:<id>") and the market all
 * open the same host, so new full-screen plugins only need a kind + one when-branch here.
 */
object PluginEntries {
    // Ordered by expected daily/weekly usage; stable order so installed plugins do not jump around.
    private val FULL_SCREEN_KINDS = listOf(
       "cycle_tracker", "habit_tracker", "interval_timer", "recovery_pack", "recipe_pack", "sdui_screen"
    )
    private val order: Map<String, Int> = FULL_SCREEN_KINDS.withIndex().associate { it.value to it.index }

    fun kindCanOpen(kind: String): Boolean = kind in order

    fun canOpen(p: PluginPackage): Boolean =
        kindCanOpen(p.kind) && (p.kind != "sdui_screen" || p.sduiScreen != null)

    /** Enabled installed plugins that have their own runnable UI, in a stable usage-oriented order. */
    fun installedRunnable(installed: List<PluginPackage>): List<PluginPackage> =
        installed.filter { it.enabled && canOpen(it) }
            .sortedWith(compareBy({ order[it.kind] ?: 99 }, { it.name }))

    fun iconFor(kind: String): ImageVector = when (kind) {
       "cycle_tracker" -> Icons.Default.Favorite
       "habit_tracker" -> Icons.Default.CheckCircle
       "interval_timer" -> Icons.Default.Timer
       "recovery_pack" -> Icons.Default.SelfImprovement
       "recipe_pack" -> Icons.Default.Restaurant
       "sdui_screen" -> Icons.Default.AutoAwesome
       "calculator" -> Icons.Default.Calculate
        else -> Icons.Default.Extension
    }
}

/**
 * Renders the full-screen UI of any installed runnable plugin by id (or safely backs out with a toast when the
 * plugin is missing, disabled or has no runnable screen). Used by Toolbox and MainActivity's overlay route.
 */
@Composable
fun PluginScreenHost(
    pluginId: String,
    state: AppState,
    app: FitApplication,
    onBack: () -> Unit,
    toast: (String) -> Unit
) {
    val palette = LocalFitPalette.current
    val plugin = state.installedPlugins.firstOrNull { it.id == pluginId && it.enabled }
    if (plugin == null || !PluginEntries.canOpen(plugin)) {
        LaunchedEffect(pluginId) {
            toast(if (plugin == null) "插件未安装或已停用" else "该插件没有可打开的独立界面")
            onBack()
        }
        return
    }
    Dialog(
        onDismissRequest = onBack,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = palette.background) {
            // V2.31: Compose's WindowInsets.navigationBars can report 0 inside an edge-to-edge Dialog, which left the
            // fixed bottom save bars (练前状态自检 / 经期跟踪 等) hidden behind the system 3-button navigation bar.
            // Read the real bottom inset straight from the dialog window's root insets (without replacing the
            // ComposeView's own insets listener) and pad the content box so every full-screen plugin page keeps its
            // last button fully above the system navigation bar / gesture area.
            val dialogView = LocalView.current
            val context = LocalContext.current
            val density = LocalDensity.current
            var navBottomPx by remember { mutableIntStateOf(0) }
            DisposableEffect(dialogView) {
                fun readNavBottomPx(): Int {
                    // 1) The host Activity window (edge-to-edge, reports real system bar insets).
                    // 2) The dialog window itself (may report 0 on some devices / API levels).
                    // 3) Resource fallback only when no window reports any navigation bar inset at all.
                    var c: android.content.Context? = context
                    var activity: android.app.Activity? = null
                    while (c is android.content.ContextWrapper) {
                        if (c is android.app.Activity) { activity = c; break }
                        c = c.baseContext
                    }
                    val actInsets = activity?.window?.decorView?.let {
                        ViewCompat.getRootWindowInsets(it)?.getInsets(WindowInsetsCompat.Type.navigationBars())
                    }
                    if (actInsets != null && actInsets.bottom > 0) return actInsets.bottom
                    if (actInsets != null && (actInsets.left > 0 || actInsets.right > 0)) return 0
                    val dlg = ViewCompat.getRootWindowInsets(dialogView)?.getInsets(WindowInsetsCompat.Type.navigationBars())?.bottom ?: 0
                    if (dlg > 0) return dlg
                    val res = context.resources
                    val id = res.getIdentifier("navigation_bar_height", "dimen", "android")
                    return if (id != 0) res.getDimensionPixelSize(id) else 0
                }
                fun refresh() {
                    val px = readNavBottomPx()
                    if (px != navBottomPx) navBottomPx = px
                }
                val layoutListener = android.view.View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> refresh() }
                dialogView.addOnLayoutChangeListener(layoutListener)
                dialogView.post { refresh() }
                onDispose { dialogView.removeOnLayoutChangeListener(layoutListener) }
            }
            val composeNavBottom = WindowInsets.navigationBars.only(WindowInsetsSides.Bottom).asPaddingValues().calculateBottomPadding()
            val bottomInsetDp = maxOf(with(density) { navBottomPx.toDp() }, composeNavBottom)
            Box(
                modifier = Modifier.fillMaxSize().padding(bottom = bottomInsetDp),
                contentAlignment = androidx.compose.ui.Alignment.TopCenter
            ) {
            // V2.26: cap plugin page width so landscape/tablet layouts do not stretch forms across the whole screen.
            Box(modifier = Modifier.fillMaxHeight().widthIn(max = 640.dp).fillMaxWidth()) {
            when (plugin.kind) {
               "cycle_tracker" -> CycleTrackerScreen(state = state, app = app, onBack = onBack, toast = toast)
               "habit_tracker" -> HabitTrackerScreen(state = state, app = app, onBack = onBack, toast = toast)
               "interval_timer" -> IntervalTimerScreen(onBack = onBack)
               "recovery_pack" -> RecoveryPackScreen(plugin = plugin, onBack = onBack)
               "recipe_pack" -> RecipePackScreen(state = state, app = app, onBack = onBack, toast = toast)
               "sdui_screen" -> if (plugin.id == "sdui_precheck") PreWorkoutCheckScreen(state = state, app = app, onBack = onBack, toast = toast) else SduiScreenView(
                    state = state, app = app, plugin = plugin, onBack = onBack, toast = toast,
                    onNavigate = { act ->
                        onBack()
                        toast("请从底部导航进入「${act.removePrefix("open_")}」对应页面")
                    }
                )
                else -> Unit
            }
            }
            }
        }
    }
}
