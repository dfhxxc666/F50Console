package dev.f50.console

import android.graphics.Color as PlatformColor
import android.os.Build
import android.view.ViewTreeObserver
import android.view.Window
import android.view.WindowInsetsController
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

val ConsoleCorner = RoundedCornerShape(24.dp)

fun ComponentActivity.configureConsoleEdges() {
    val transparent = SystemBarStyle.auto(PlatformColor.TRANSPARENT, PlatformColor.TRANSPARENT)
    enableEdgeToEdge(statusBarStyle = transparent, navigationBarStyle = transparent)
    window.isNavigationBarContrastEnforced = false
    @Suppress("DEPRECATION")
    window.isStatusBarContrastEnforced = false
}

@Composable
fun ConsoleBarContrast(window: Window, top: Color, bottom: Color) {
    val lightStatus = top.luminance() > .18f
    val lightNavigation = bottom.luminance() > .18f
    val decor = window.decorView
    fun update() {
        WindowCompat.getInsetsController(window, decor).apply {
            isAppearanceLightStatusBars = lightStatus
            isAppearanceLightNavigationBars = lightNavigation
        }
        if (Build.VERSION.SDK_INT >= 30) {
            val status = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
            val navigation = WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            val appearance = (if (lightStatus) status else 0) or (if (lightNavigation) navigation else 0)
            window.insetsController?.setSystemBarsAppearance(appearance, status or navigation)
        }
    }
    DisposableEffect(window, lightStatus, lightNavigation) {
        val refresh = Runnable { update() }
        fun refreshAfterLayout() {
            decor.removeCallbacks(refresh)
            decor.postOnAnimation(refresh)
            if (EXPERIMENTAL_GLASS) decor.postDelayed(refresh, 250)
        }
        val focus = ViewTreeObserver.OnWindowFocusChangeListener { focused ->
            if (focused) refreshAfterLayout()
        }
        decor.viewTreeObserver.addOnWindowFocusChangeListener(focus)
        update()
        refreshAfterLayout()
        onDispose {
            decor.removeCallbacks(refresh)
            if (decor.viewTreeObserver.isAlive) decor.viewTreeObserver.removeOnWindowFocusChangeListener(focus)
        }
    }
}

@Composable
fun GlassBackdrop() {
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < .2f
    Box(Modifier.fillMaxSize().let { frame ->
        frame.glassOptics(dark, card = false) ?: frame.background(Brush.linearGradient(
        if (dark) listOf(Color(0xff24413e), colors.background, Color(0xff172c38))
        else listOf(Color(0xffdceada), colors.background, Color(0xffdbe8ef))
    )).background(Brush.radialGradient(
        listOf(colors.primary.copy(alpha = if (dark) .14f else .12f), Color.Transparent),
        center = Offset(120f, 40f), radius = 550f
    ))
    })
}

@Composable
fun Modifier.glassSurface(accented: Boolean = false, selected: Boolean = false, pressDepth: Float = 0f): Modifier {
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < .2f
    val base = if (accented) colors.primaryContainer else colors.surface
    val rim = if (dark) Color.White else colors.primary
    val shape = clip(ConsoleCorner)
    return shape.glassOptics(dark, card = true, accented, selected, pressDepth)
        ?: shape.background(Brush.linearGradient(listOf(
        base.copy(alpha = if (dark) .72f else .82f),
        colors.surfaceVariant.copy(alpha = if (dark) .58f else .53f),
        base.copy(alpha = .87f),
    ))).border(1.dp, Brush.linearGradient(listOf(
        rim.copy(alpha = if (selected) .85f else if (dark) .29f else .22f),
        rim.copy(alpha = .04f),
        rim.copy(alpha = if (selected) .62f else .18f),
    )), ConsoleCorner)
}
