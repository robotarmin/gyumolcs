package com.fruitlauncher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fruitlauncher.R
import kotlin.math.cos
import kotlin.math.sin

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun interFont(w: Int) = Font(
    R.font.inter,
    weight = FontWeight(w),
    variationSettings = FontVariation.Settings(FontVariation.weight(w)),
)

/** Inter is the closest freely licensed match to SF Pro. */
val Inter = FontFamily(interFont(300), interFont(400), interFont(500), interFont(600), interFont(700), interFont(800))

val LocalDark = staticCompositionLocalOf { false }

object Ios {
    val red = Color(0xFFFF3B30)
    val blue = Color(0xFF0A84FF)
    val green = Color(0xFF34C759)
    val orange = Color(0xFFFF9500)
    fun label(dark: Boolean) = if (dark) Color.White else Color.Black
    fun secondary(dark: Boolean) = if (dark) Color(0x99EBEBF5) else Color(0x993C3C43)
    fun separator(dark: Boolean) = if (dark) Color(0x40FFFFFF) else Color(0x26000000)

    val iconLabel = TextStyle(
        fontFamily = Inter, fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = Color.White,
        letterSpacing = 0.sp, shadow = Shadow(Color(0x66000000), Offset(0f, 1f), 3f),
    )
    val body = TextStyle(fontFamily = Inter, fontSize = 16.sp, fontWeight = FontWeight.Normal, letterSpacing = (-0.2).sp)
    val bodyMedium = body.copy(fontWeight = FontWeight.Medium)
    val subhead = TextStyle(fontFamily = Inter, fontSize = 15.sp, fontWeight = FontWeight.Normal, letterSpacing = (-0.15).sp)
    val callout = TextStyle(fontFamily = Inter, fontSize = 15.sp, fontWeight = FontWeight.Normal, letterSpacing = (-0.15).sp)
    val footnote = TextStyle(fontFamily = Inter, fontSize = 13.sp, fontWeight = FontWeight.Normal, letterSpacing = (-0.05).sp)
    val caption = TextStyle(fontFamily = Inter, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    val headline = TextStyle(fontFamily = Inter, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp)
    val title2 = TextStyle(fontFamily = Inter, fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp)
    val title1 = TextStyle(fontFamily = Inter, fontSize = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp)
}

/** Small set of SF-Symbol-like line glyphs, drawn on a 24-unit grid. */
enum class G { Search, Close, Plus, Minus, Info, Grid, Trash, Pencil, Check, Chevron, Arrow, Sun, Moon, Cloud, Rain, Snow, Bolt, Mic, Brush, Photo, Pages, Gear, Widget, Home, Share, Lock, Back, WApp, WSmall, WMedium, WLarge, IconSize, Compose, MinusCircle, Drop }

@Composable
fun Glyph(g: G, tint: Color, size: Dp = 20.dp, stroke: Float = 1.9f, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) { drawGlyph(g, tint, stroke) }
}

fun DrawScope.drawGlyph(g: G, tint: Color, strokeW: Float = 1.9f) {
    val u = size.minDimension / 24f
    val st = Stroke(width = strokeW * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
    fun p(x: Float, y: Float) = Offset(x * u, y * u)
    fun line(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(tint, p(x1, y1), p(x2, y2), st.width, StrokeCap.Round)
    fun path(block: Path.() -> Unit, fill: Boolean = false) {
        val pa = Path().apply(block)
        if (fill) drawPath(pa, tint) else drawPath(pa, tint, style = st)
    }
    fun Path.m(x: Float, y: Float) = moveTo(x * u, y * u)
    fun Path.l(x: Float, y: Float) = lineTo(x * u, y * u)
    fun Path.q(cx: Float, cy: Float, x: Float, y: Float) = quadraticTo(cx * u, cy * u, x * u, y * u)
    fun circle(cx: Float, cy: Float, r: Float, fill: Boolean = false) =
        if (fill) drawCircle(tint, r * u, p(cx, cy)) else drawCircle(tint, r * u, p(cx, cy), style = st)
    fun rrect(x: Float, y: Float, w: Float, h: Float, r: Float, fill: Boolean = false) {
        val cr = androidx.compose.ui.geometry.CornerRadius(r * u)
        if (fill) drawRoundRect(tint, p(x, y), Size(w * u, h * u), cr) else drawRoundRect(tint, p(x, y), Size(w * u, h * u), cr, style = st)
    }
    when (g) {
        G.Search -> { circle(10.5f, 10.5f, 6.5f); line(15.2f, 15.2f, 20.5f, 20.5f) }
        G.Close -> { line(6f, 6f, 18f, 18f); line(18f, 6f, 6f, 18f) }
        G.Plus -> { line(12f, 5f, 12f, 19f); line(5f, 12f, 19f, 12f) }
        G.Minus -> line(5.5f, 12f, 18.5f, 12f)
        G.Info -> { circle(12f, 12f, 9f); line(12f, 11f, 12f, 16.5f); circle(12f, 7.6f, 1.2f, fill = true) }
        G.Grid -> { rrect(4f, 4f, 7f, 7f, 2f); rrect(13f, 4f, 7f, 7f, 2f); rrect(4f, 13f, 7f, 7f, 2f); rrect(13f, 13f, 7f, 7f, 2f) }
        G.Trash -> { line(4f, 6.5f, 20f, 6.5f); path({ m(6f, 6.5f); l(7.2f, 20f); l(16.8f, 20f); l(18f, 6.5f) }); path({ m(9f, 6.5f); l(9.5f, 3.8f); l(14.5f, 3.8f); l(15f, 6.5f) }) }
        G.Pencil -> { path({ m(15.5f, 4.5f); l(19.5f, 8.5f); l(9f, 19f); l(4.5f, 19.5f); l(5f, 15f); close() }) }
        G.Check -> path({ m(5f, 12.5f); l(10f, 17.5f); l(19f, 6.5f) })
        G.Chevron -> path({ m(9f, 5f); l(16f, 12f); l(9f, 19f) })
        G.Back -> path({ m(15f, 5f); l(8f, 12f); l(15f, 19f) })
        G.Arrow -> path({ m(20f, 4f); l(4f, 11f); l(11.5f, 12.5f); l(13f, 20f); close() }, fill = true)
        G.Sun -> {
            circle(12f, 12f, 4.2f, fill = true)
            for (i in 0 until 8) {
                val a = i * Math.PI.toFloat() / 4f
                line(12f + cos(a) * 6.8f, 12f + sin(a) * 6.8f, 12f + cos(a) * 9.3f, 12f + sin(a) * 9.3f)
            }
        }
        G.Moon -> path({ m(15f, 3.5f); q(6f, 4.5f, 6.5f, 12.5f); q(8f, 20.5f, 17.5f, 19f); q(11f, 15f, 15f, 3.5f); close() }, fill = true)
        G.Cloud -> path({ m(7f, 18f); q(2.5f, 18f, 3f, 14f); q(3.8f, 10.5f, 7.5f, 11f); q(8.5f, 5.5f, 13.5f, 6f); q(18f, 6.8f, 18f, 11f); q(21.5f, 11.5f, 21f, 15f); q(20.5f, 18f, 17f, 18f); close() }, fill = true)
        G.Rain -> {
            path({ m(7f, 14f); q(2.5f, 14f, 3f, 10f); q(3.8f, 6.5f, 7.5f, 7f); q(8.5f, 1.5f, 13.5f, 2f); q(18f, 2.8f, 18f, 7f); q(21.5f, 7.5f, 21f, 11f); q(20.5f, 14f, 17f, 14f); close() }, fill = true)
            line(8f, 17f, 7f, 20.5f); line(12.5f, 17f, 11.5f, 20.5f); line(17f, 17f, 16f, 20.5f)
        }
        G.Snow -> { line(12f, 3f, 12f, 21f); line(4.2f, 7.5f, 19.8f, 16.5f); line(4.2f, 16.5f, 19.8f, 7.5f) }
        G.Bolt -> path({ m(13.5f, 2.5f); l(5f, 13.5f); l(11.5f, 13.5f); l(10.5f, 21.5f); l(19f, 10.5f); l(12.5f, 10.5f); close() }, fill = true)
        G.Drop -> path({ m(12f, 3f); q(5.5f, 10.5f, 5.5f, 14.5f); q(5.5f, 21f, 12f, 21f); q(18.5f, 21f, 18.5f, 14.5f); q(18.5f, 10.5f, 12f, 3f); close() }, fill = true)
        G.Mic -> { rrect(9f, 3f, 6f, 11f, 3f); path({ m(5.5f, 11f); q(5.5f, 17.5f, 12f, 17.5f); q(18.5f, 17.5f, 18.5f, 11f) }); line(12f, 17.5f, 12f, 21f) }
        G.Brush -> { path({ m(19.5f, 4.5f); l(11f, 13f) }); path({ m(10.5f, 13.5f); q(7f, 13f, 6.5f, 16.5f); q(6.2f, 19f, 4f, 19.5f); q(10f, 21.5f, 12f, 17f); q(12.5f, 15.2f, 10.5f, 13.5f); close() }, fill = true) }
        G.Photo -> { rrect(3f, 5f, 18f, 14f, 3f); path({ m(3.5f, 16.5f); l(9f, 11f); l(13f, 15f); l(15.5f, 12.5f); l(20.5f, 17.5f) }); circle(16f, 9f, 1.4f, fill = true) }
        G.Pages -> { rrect(6f, 3f, 12f, 18f, 3f); line(10f, 17f, 14f, 17f) }
        G.Gear -> {
            circle(12f, 12f, 3.2f)
            for (i in 0 until 8) {
                val a = i * Math.PI.toFloat() / 4f
                line(12f + cos(a) * 6.2f, 12f + sin(a) * 6.2f, 12f + cos(a) * 8.8f, 12f + sin(a) * 8.8f)
            }
            circle(12f, 12f, 6.3f)
        }
        G.Widget -> { rrect(3.5f, 3.5f, 7.5f, 7.5f, 2f); rrect(13f, 3.5f, 7.5f, 7.5f, 3.75f); rrect(3.5f, 13f, 17f, 7.5f, 2f) }
        G.Home -> path({ m(4f, 11f); l(12f, 4f); l(20f, 11f); m(6.5f, 9.5f); l(6.5f, 20f); l(17.5f, 20f); l(17.5f, 9.5f) })
        G.Share -> { path({ m(8f, 7.5f); l(12f, 3.5f); l(16f, 7.5f) }); line(12f, 3.5f, 12f, 14.5f); path({ m(8.5f, 10.5f); l(5.5f, 10.5f); l(5.5f, 20.5f); l(18.5f, 20.5f); l(18.5f, 10.5f); l(15.5f, 10.5f) }) }
        // widget size picker (context menu) and icon size toggle (Customize)
        G.WApp -> { rrect(4f, 4f, 7f, 7f, 2f, fill = true); rrect(13f, 4f, 7f, 7f, 2f, fill = true); rrect(4f, 13f, 7f, 7f, 2f, fill = true); rrect(13f, 13f, 7f, 7f, 2f, fill = true) }
        G.WSmall -> { rrect(5f, 5f, 14f, 14f, 3.5f); rrect(7.5f, 7.5f, 4f, 4f, 1f, fill = true) }
        G.WMedium -> { rrect(1.5f, 7f, 21f, 10f, 3f); rrect(4f, 9.5f, 4f, 4f, 1f, fill = true); line(4f, 15f, 15f, 15f) }
        G.WLarge -> { rrect(4f, 2f, 16f, 20f, 3.5f); rrect(6.5f, 4.5f, 4f, 4f, 1f, fill = true); line(6.5f, 13.5f, 17.5f, 13.5f); line(6.5f, 16.5f, 17.5f, 16.5f); line(6.5f, 19f, 13f, 19f) }
        G.IconSize -> { rrect(2.5f, 13f, 7.5f, 7.5f, 2.2f, fill = true); rrect(11.5f, 3.5f, 10f, 10f, 3f) }
        G.Compose -> { path({ m(12.5f, 4.5f); l(6.5f, 4.5f); q(4f, 4.5f, 4f, 7f); l(4f, 17.5f); q(4f, 20f, 6.5f, 20f); l(17f, 20f); q(19.5f, 20f, 19.5f, 17.5f); l(19.5f, 11.5f) }); path({ m(18f, 3.5f); l(20.5f, 6f); l(12.5f, 14f); l(9.5f, 14.5f); l(10f, 11.5f); close() }) }
        G.MinusCircle -> { circle(12f, 12f, 9f); line(7.8f, 12f, 16.2f, 12f) }
        G.Lock -> { rrect(5f, 10.5f, 14f, 10f, 2.5f, fill = true); path({ m(8f, 10.5f); l(8f, 7.5f); q(8f, 3.5f, 12f, 3.5f); q(16f, 3.5f, 16f, 7.5f); l(16f, 10.5f) }) }
    }
}
