package dev.f50.console

import android.content.Intent
import android.content.ClipData
import android.content.ClipboardManager
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.net.ConnectivityManager
import android.net.Network
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.Canvas
import androidx.compose.material3.Shapes
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import android.view.HapticFeedbackConstants
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt

private val darkColors = darkColorScheme(
    background = Color(0xff102325), surface = Color(0xff162d30),
    surfaceVariant = Color(0xff233c3d), onSurfaceVariant = Color(0xffbbcecc),
    primary = Color(0xffd6ee98), onPrimary = Color(0xff243312),
    primaryContainer = Color(0xff2d4944), onPrimaryContainer = Color(0xffe4f0d4),
)
private val lightColors = lightColorScheme(
    background = Color(0xfff3f6ed), surface = Color(0xfffcfdf7),
    surfaceVariant = Color(0xffe2ebe1), onSurfaceVariant = Color(0xff405650),
    primary = Color(0xff3b6236), onPrimary = Color.White,
    primaryContainer = Color(0xffdceac9), onPrimaryContainer = Color(0xff203e20),
)
private val HomeLabelInset = 14.dp

@Composable
fun ConsoleTheme(mode: String = "system", content: @Composable () -> Unit) {
    val dark = mode == "dark" || (mode == "system" && isSystemInDarkTheme())
    MaterialTheme(
        colorScheme = if (dark) darkColors else lightColors,
        shapes = Shapes(
            small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(18.dp),
            large = ConsoleCorner, extraLarge = ConsoleCorner,
        ),
        content = content,
    )
}

@Composable
fun PageBar(title: String, back: (() -> Unit)? = null, sidePadding: androidx.compose.ui.unit.Dp = 16.dp,
    foreground: Color = MaterialTheme.colorScheme.onSurface,
    titleInset: androidx.compose.ui.unit.Dp = if (back == null) 0.dp else 6.dp,
    actions: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(horizontal = sidePadding, vertical = 5.dp)
        .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically) {
        CompositionLocalProvider(LocalContentColor provides foreground) {
            back?.let {
                IconButton(onClick = it) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") }
            }
            Text(title, Modifier.weight(1f).padding(start = titleInset, end = 4.dp),
                color = foreground, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            actions()
        }
    }
}

class MainActivity : ComponentActivity() {
    private val prefs by lazy { getSharedPreferences("home", MODE_PRIVATE) }
    private var theme by mutableStateOf("system")
    private var entries by mutableStateOf(Entry.entries.toList())
    private var stock by mutableStateOf(Reach.CHECKING)
    private var openwrt by mutableStateOf(Reach.CHECKING)
    private var checkedAt by mutableStateOf("")
    private var logVisible by mutableStateOf(false)
    private var metaSetupVisible by mutableStateOf(false)
    private var statusJob: Job? = null
    private var pendingEntry: Entry? = null
    private var pendingExternalBrowser = false
    private var pendingPanelSetup = false
    private var pendingPermission = false
    private val logs by lazy { FaultController(this) }
    private val lan = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        pendingPermission = false
        val entry = pendingEntry
        pendingEntry = null
        if (granted && entry != null) open(entry, pendingExternalBrowser, pendingPanelSetup)
        else refresh()
    }
    private val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) = runOnUiThread { refresh() }
        override fun onLost(network: Network) = runOnUiThread { refresh() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureConsoleEdges()
        theme = prefs.getString("theme", "system") ?: "system"
        val saved = prefs.getString("order", "").orEmpty().split(",")
            .mapNotNull { name -> Entry.entries.find { it.name == name } }.distinct()
        entries = saved + Entry.entries.filterNot(saved::contains)
        logVisible = savedInstanceState?.getBoolean("logs") == true
        if (logVisible) logs.refresh()
        setContent {
            ConsoleTheme(theme) {
                val background = MaterialTheme.colorScheme.background
                ConsoleBarContrast(window, background, background)
                val homeScroll = rememberLazyGridState()
                Surface(Modifier.fillMaxSize(), color = background) {
                    Box(Modifier.fillMaxSize()) {
                        GlassBackdrop()
                        val safeInsets = if (EXPERIMENTAL_GLASS && !logVisible) {
                            WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                        } else WindowInsets.safeDrawing
                        Box(Modifier.fillMaxSize().windowInsetsPadding(safeInsets).imePadding()) {
                            if (logVisible) {
                                BackHandler { logVisible = false }
                                FaultPage(logs, onBack = { logVisible = false }, requestLan = { requestLan(null) })
                            } else Home(homeScroll)
                        }
                    }
                    if (metaSetupVisible) AlertDialog(
                        onDismissRequest = { metaSetupVisible = false },
                        title = { Text("连接 MetaCubeXD") },
                        text = {
                            Text("首次连接时，在「后端地址」粘贴 ${Service.CLASH.origin}，再填写 OpenClash 的管理页面登录密钥。手机浏览器会保存连接。")
                        },
                        confirmButton = { TextButton(onClick = { launchMeta(true) }) { Text("复制地址并打开") } },
                        dismissButton = { TextButton(onClick = { launchMeta(false) }) { Text("已配置，直接打开") } },
                    )
                }
            }
        }
        acceptShortcut(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        acceptShortcut(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("logs", logVisible)
        super.onSaveInstanceState(outState)
    }

    override fun onStart() {
        super.onStart()
        runCatching { getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(callback) }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onStop() {
        runCatching { getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(callback) }
        statusJob?.cancel()
        super.onStop()
    }

    private fun acceptShortcut(intent: Intent) {
        if (intent.action != SHORTCUT) return
        val name = intent.getStringExtra("entry") ?: return
        intent.removeExtra("entry")
        Entry.entries.find { it.name == name }?.let(::open)
    }

    private fun requestLan(entry: Entry?, externalBrowser: Boolean = false, panelSetup: Boolean = false) {
        if (!needsLanPermission(this) || pendingPermission) return
        pendingEntry = entry
        pendingExternalBrowser = externalBrowser
        pendingPanelSetup = panelSetup
        pendingPermission = true
        lan.launch(LAN_PERMISSION)
    }

    private fun refresh() {
        statusJob?.cancel()
        if (needsLanPermission(this)) {
            stock = Reach.PERMISSION
            openwrt = Reach.PERMISSION
            return
        }
        stock = Reach.CHECKING
        openwrt = Reach.CHECKING
        statusJob = lifecycleScope.launch {
            val a = async(Dispatchers.IO) { probe(Service.STOCK) }
            val b = async(Dispatchers.IO) { probe(Service.LUCI) }
            launch { stock = a.await() }
            launch { openwrt = b.await() }
            a.await()
            b.await()
            checkedAt = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date())
        }
    }

    private fun open(entry: Entry, externalBrowser: Boolean = false, panelSetup: Boolean = false) {
        if (entry == Entry.LOG) {
            logVisible = true
            logs.refresh()
            return
        }
        if (!EXPERIMENTAL_GLASS && externalBrowser && entry == Entry.META && !prefs.getBoolean("meta_setup_shown", false)) {
            metaSetupVisible = true
            return
        }
        if (externalBrowser && entry.supportsExternalBrowser && entry.service?.let { openBrowser(this, it, entry.url, theme) } == true) {
            return
        }
        if (needsLanPermission(this)) {
            requestLan(entry, externalBrowser, panelSetup)
            return
        }
        val screen = when (entry.service) {
            Service.LUCI -> LuciActivity::class.java
            Service.CLASH -> ClashActivity::class.java
            Service.FILES -> FilesActivity::class.java
            Service.STOCK -> StockActivity::class.java
            Service.TOOLS -> ToolsActivity::class.java
            null -> return
        }
        startActivity(Intent(this, screen).putExtra("entry", entry.name).putExtra("theme", theme)
            .putExtra("panel_setup", panelSetup))
        if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
            @Suppress("DEPRECATION")
            overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        }
    }

    private fun launchMeta(copyAddress: Boolean) {
        metaSetupVisible = false
        prefs.edit().putBoolean("meta_setup_shown", true).apply()
        if (copyAddress) {
            getSystemService(ClipboardManager::class.java)
                .setPrimaryClip(ClipData.newPlainText("F50 控制器", Service.CLASH.origin))
            val setup = Entry.META.panelSetupUrl ?: Entry.META.url
            if (!EXPERIMENTAL_GLASS && openBrowser(this, Service.CLASH, setup, theme)) return
            open(Entry.META, panelSetup = true)
        } else open(Entry.META)
    }

    private fun move(entry: Entry, next: Int) {
        val index = entries.indexOf(entry)
        if (index < 0 || next !in entries.indices || index == next) return
        entries = entries.toMutableList().apply { add(next, removeAt(index)) }
        prefs.edit().putString("order", entries.joinToString(",") { it.name }).apply()
    }

    private fun pin(entry: Entry) {
        val manager = getSystemService(ShortcutManager::class.java)
        if (manager.isRequestPinShortcutSupported) {
            manager.requestPinShortcut(ShortcutInfo.Builder(this, entry.name)
                .setShortLabel(entry.title)
                .setIcon(Icon.createWithResource(this, R.drawable.ic_f50))
                .setIntent(Intent(this, MainActivity::class.java).setAction(SHORTCUT).putExtra("entry", entry.name))
                .build(), null)
        }
    }

    @Composable
    private fun Home(scroll: LazyGridState) {
        val positions = remember { mutableMapOf<Entry, Rect>() }
        var viewport by remember { mutableStateOf(Rect.Zero) }
        var dragged by remember { mutableStateOf<Entry?>(null) }
        var finger by remember { mutableStateOf(Offset.Zero) }
        var grab by remember { mutableStateOf(Offset.Zero) }
        var dragWidth by remember { mutableStateOf(0f) }
        var target by remember { mutableStateOf<Entry?>(null) }
        val density = LocalDensity.current
        val edge = with(density) { 54.dp.toPx() }
        val horizontalGap = with(density) { 10.dp.toPx() }
        val animations = android.animation.ValueAnimator.areAnimatorsEnabled()
        val lift by animateFloatAsState(
            targetValue = if (dragged != null && animations) 1.035f else 1f,
            animationSpec = spring(dampingRatio = .70f, stiffness = Spring.StiffnessMedium),
            label = "card lift",
        )

        fun targetAt(point: Offset): Entry? =
            if (viewport.contains(point + viewport.topLeft)) {
                positions.entries.firstOrNull { (_, rect) ->
                    rect.inflate(horizontalGap / 2).contains(point + viewport.topLeft)
                }?.key
            } else null

        fun updateTarget() {
            val next = targetAt(finger) ?: return
            if (target != next) {
                target = next
                performDragHaptic(HapticFeedbackConstants.CLOCK_TICK)
            }
        }

        fun finishDrag(commit: Boolean) {
            val source = dragged
            val destination = target
            if (commit && source != null && destination != null && source != destination) {
                move(source, entries.indexOf(destination))
                performDragHaptic(HapticFeedbackConstants.CONFIRM)
            }
            dragged = null
            target = null
        }

        LaunchedEffect(dragged, scroll) {
            if (dragged == null) return@LaunchedEffect
            while (dragged != null) {
                val speed = when {
                    finger.y < edge -> ((finger.y - edge) * .23f).coerceAtLeast(-22f)
                    finger.y > viewport.height - edge -> ((finger.y - viewport.height + edge) * .23f).coerceAtMost(22f)
                    else -> 0f
                }
                if (speed != 0f) scroll.scrollBy(speed)
                updateTarget()
                delay(16)
            }
        }

        Box(Modifier.fillMaxSize()) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.fillMaxSize()
                    .onGloballyPositioned { viewport = it.boundsInRoot() }
                    .pointerInput(Unit) {
                        detectDragGesturesAfterLongPress(
                            onDragStart = { point ->
                                val entry = targetAt(point)
                                val rect = positions[entry]
                                if (entry != null && rect != null) {
                                    dragged = entry
                                    finger = point
                                    grab = point + viewport.topLeft - rect.topLeft
                                    dragWidth = rect.width
                                    target = entry
                                    performDragHaptic(HapticFeedbackConstants.LONG_PRESS)
                                }
                            },
                            onDrag = { change, _ ->
                                if (dragged != null) {
                                    change.consume()
                                    finger = change.position
                                    updateTarget()
                                }
                            },
                            onDragEnd = { finishDrag(true) },
                            onDragCancel = { finishDrag(false) },
                        )
                    },
                state = scroll,
                contentPadding = if (EXPERIMENTAL_GLASS) {
                    androidx.compose.foundation.layout.PaddingValues(start = 16.dp, end = 16.dp,
                        bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding())
                } else androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    PageBar("F50 控制台", sidePadding = 0.dp, titleInset = HomeLabelInset) {
                        IconButton(onClick = { if (needsLanPermission(this@MainActivity)) requestLan(null) else refresh() }) {
                            Icon(Icons.Default.Refresh, "刷新状态")
                        }
                        IconButton(onClick = {
                            theme = when (theme) { "system" -> "light"; "light" -> "dark"; else -> "system" }
                            prefs.edit().putString("theme", theme).apply()
                        }) { ThemeGlyph(theme) }
                    }
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            StatusCard("OpenWrt 后台", openwrt, Modifier.weight(1f))
                            StatusCard("原厂后台", stock, Modifier.weight(1f))
                        }
                        if (openwrt == Reach.PERMISSION) {
                            TextButton(onClick = { requestLan(null) }) { Text("允许访问局域网") }
                        } else if (checkedAt.isNotEmpty()) {
                            Text("上次检测 $checkedAt", Modifier.padding(start = HomeLabelInset),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                items(entries, key = { it.name }) { entry ->
                    androidx.compose.runtime.DisposableEffect(entry) {
                        onDispose { positions.remove(entry) }
                    }
                    val placement = if (animations) Modifier.animateItem(
                        fadeInSpec = null, fadeOutSpec = null,
                        placementSpec = spring(dampingRatio = .78f, stiffness = Spring.StiffnessMediumLow),
                    ) else Modifier
                    EntryCard(entry, placement
                        .onGloballyPositioned { positions[entry] = Rect(it.positionInRoot(), Size(it.size.width.toFloat(), it.size.height.toFloat())) }
                        .alpha(if (entry == dragged) .30f else 1f),
                        selected = dragged != null && entry == target && entry != dragged)
                }
                item(span = { GridItemSpan(maxLineSpan) }) { Box(Modifier.padding(bottom = 12.dp)) }
            }
            dragged?.let { entry ->
                Box(Modifier.offset {
                    val point = finger - grab
                    IntOffset(point.x.roundToInt(), point.y.roundToInt())
                }.width(with(density) { dragWidth.toDp() }).scale(lift)
                    .shadow(10.dp, ConsoleCorner).glassSurface(accented = true, selected = true)) {
                    EntryLabel(entry, actions = {
                        Box(Modifier.padding(24.dp))
                    })
                }
            }
        }
    }

    private fun performDragHaptic(effect: Int) {
        val compatible = if (effect == HapticFeedbackConstants.CONFIRM && android.os.Build.VERSION.SDK_INT < 30) {
            HapticFeedbackConstants.VIRTUAL_KEY
        } else effect
        window.decorView.performHapticFeedback(compatible)
    }

    @Composable
    private fun ThemeGlyph(mode: String) {
        val color = MaterialTheme.colorScheme.primary
        val label = when (mode) {
            "light" -> "当前浅色，切换深色"
            "dark" -> "当前深色，切换跟随系统"
            else -> "当前跟随系统，切换浅色"
        }
        Canvas(Modifier.size(22.dp).semantics {
            this.contentDescription = label
        }) {
            val radius = size.minDimension * .23f
            when (mode) {
                "light" -> {
                    drawCircle(color, radius)
                    for (i in 0..7) {
                        val angle = i * Math.PI / 4
                        val direction = Offset(kotlin.math.cos(angle).toFloat(), kotlin.math.sin(angle).toFloat())
                        drawLine(color, center + direction * (radius * 1.43f),
                            center + direction * (radius * 1.92f), 1.5.dp.toPx(),
                            cap = androidx.compose.ui.graphics.StrokeCap.Round)
                    }
                }
                "dark" -> {
                    val crescent = androidx.compose.ui.graphics.Path.combine(
                        androidx.compose.ui.graphics.PathOperation.Difference,
                        androidx.compose.ui.graphics.Path().apply { addOval(Rect(center, radius * 1.65f)) },
                        androidx.compose.ui.graphics.Path().apply {
                            addOval(Rect(center + Offset(radius * .9f, -radius * .65f), radius * 1.53f))
                        },
                    )
                    drawPath(crescent, color)
                }
                else -> {
                    drawCircle(color, radius * 1.65f, style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()))
                    val edge = radius * 1.65f
                    drawArc(color, -90f, 180f, true, center - Offset(edge, edge), Size(edge * 2, edge * 2))
                }
            }
        }
    }

    @Composable
    private fun StatusCard(title: String, reach: Reach, modifier: Modifier) {
        val colors = MaterialTheme.colorScheme
        Column(modifier.glassSurface(accented = true).padding(HomeLabelInset)) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = colors.onSurface)
            Text(reach.label, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleMedium,
                color = colors.onSurface, fontWeight = FontWeight.Bold)
        }
    }

    @Composable
    private fun EntryCard(entry: Entry, modifier: Modifier, selected: Boolean) {
        var menu by remember(entry) { mutableStateOf(false) }
        val touches = remember(entry) { MutableInteractionSource() }
        val pressed by touches.collectIsPressedAsState()
        val active = pressed && android.animation.ValueAnimator.areAnimatorsEnabled()
        val scale by animateFloatAsState(if (active) .98f else 1f,
            animationSpec = if (EXPERIMENTAL_GLASS) {
                spring(dampingRatio = .72f, stiffness = Spring.StiffnessMedium, visibilityThreshold = .0005f)
            } else spring(), label = "card press")
        Box(modifier.scale(scale).glassSurface(selected = selected, pressDepth = (1f - scale) / .02f).clickable(
            interactionSource = touches, indication = androidx.compose.material3.ripple(), onClick = { open(entry) }
        ).semantics {
            val index = entries.indexOf(entry)
            customActions = listOfNotNull(
                if (index > 0) CustomAccessibilityAction("向前移动") { move(entry, index - 1); true } else null,
                if (index < entries.lastIndex) CustomAccessibilityAction("向后移动") { move(entry, index + 1); true } else null,
            )
        }) {
            EntryLabel(entry) {
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "${entry.title}选项") }
                    DropdownMenu(menu, { menu = false }) {
                        if (entry == Entry.META) DropdownMenuItem(text = { Text("配置控制器") }, onClick = {
                            menu = false
                            metaSetupVisible = true
                        })
                        if (entry.supportsExternalBrowser) DropdownMenuItem(text = { Text("在浏览器打开") }, onClick = {
                            menu = false
                            open(entry, externalBrowser = true)
                        })
                        DropdownMenuItem(text = { Text("添加到桌面") }, onClick = { menu = false; pin(entry) })
                    }
                }
            }
        }
    }

    @Composable
    private fun EntryLabel(entry: Entry, actions: @Composable () -> Unit) {
        Column(Modifier.padding(start = HomeLabelInset, bottom = 14.dp, end = 4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = MaterialTheme.colorScheme.primary)
                Box(Modifier.weight(1f))
                actions()
            }
            Text(entry.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(entry.caption, Modifier.padding(top = 3.dp), style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    companion object {
        private const val SHORTCUT = "dev.f50.console.OPEN_ENTRY"
    }
}
