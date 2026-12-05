package com.fruitlauncher.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** iOS inset-grouped table section. */
@Composable
fun Group(header: String? = null, footer: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        if (header != null) BasicText(
            header.uppercase(), Modifier.padding(start = 16.dp, bottom = 7.dp),
            style = Ios.footnote.copy(color = Ios.secondary),
        )
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(Color.White.copy(alpha = 0.09f)),
            content = content,
        )
        if (footer != null) BasicText(
            footer, Modifier.padding(start = 16.dp, end = 16.dp, top = 7.dp),
            style = Ios.footnote.copy(color = Ios.secondary),
        )
        Spacer(Modifier.height(22.dp))
    }
}

@Composable
fun Divider(inset: Int = 16) {
    Box(Modifier.padding(start = inset.dp).fillMaxWidth().height(0.5.dp).background(Ios.separator))
}

@Composable
fun NavRow(label: String, value: String? = null, color: Color? = null, glyph: G? = null, chevron: Boolean = true, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 50.dp).tapOnly(onClick).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (glyph != null) {
            Box(Modifier.size(30.dp).background(color ?: Ios.blue, RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
                Glyph(glyph, Color.White, 18.dp, stroke = 2.1f)
            }
            Spacer(Modifier.width(12.dp))
        }
        BasicText(label, Modifier.weight(1f), style = Ios.body.copy(color = if (glyph == null && color != null) color else Ios.label), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (value != null) BasicText(value, style = Ios.body.copy(color = Ios.secondary))
        if (chevron) {
            Spacer(Modifier.width(6.dp))
            Glyph(G.Chevron, Ios.secondary, 14.dp, stroke = 2.4f)
        }
    }
}

@Composable
fun ToggleRow(label: String, checked: Boolean, sub: String? = null, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 50.dp).tapOnly { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            BasicText(label, style = Ios.body.copy(color = Ios.label))
            if (sub != null) BasicText(sub, style = Ios.footnote.copy(color = Ios.secondary))
        }
        Switch(checked)
    }
}

@Composable
fun Switch(on: Boolean) {
    val bg by animateColorAsState(if (on) Ios.green else Color(0xFF39393D), label = "sw")
    val x by animateDpAsState(if (on) 22.dp else 2.dp, spring(0.7f, 600f), label = "sx")
    Box(Modifier.size(51.dp, 31.dp).background(bg, CircleShape)) {
        Box(Modifier.offset(x, 2.dp).size(27.dp).shadow(3.dp, CircleShape).background(Color.White, CircleShape))
    }
}

/** iOS slider; [value] in 0..1. Optional custom track brush (e.g. hue rainbow). */
@Composable
fun Slider(value: Float, onChange: (Float) -> Unit, modifier: Modifier = Modifier, track: Brush? = null) {
    val cb by androidx.compose.runtime.rememberUpdatedState(onChange)
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(36.dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    val w = size.width.toFloat()
                    fun set(x: Float) = cb((x / w).coerceIn(0f, 1f))
                    set(down.position.x)
                    while (true) {
                        val ev = awaitPointerEvent()
                        val c = ev.changes.firstOrNull() ?: break
                        if (!c.pressed) break
                        set(c.position.x); c.consume()
                    }
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val full = maxWidth
        val trackMod = Modifier.fillMaxWidth().height(if (track != null) 10.dp else 4.dp).clip(CircleShape)
        if (track != null) Box(trackMod.background(track)) else {
            Box(trackMod.background(Color(0xFF3A3A3C)))
            Box(Modifier.width(full * value).height(4.dp).clip(CircleShape).background(Ios.blue))
        }
        Box(
            Modifier
                .offset((full - 28.dp) * value)
                .size(28.dp)
                .shadow(4.dp, CircleShape)
                .background(Color.White, CircleShape),
        )
    }
}

/** A quieter iOS slider: hairline track and a small knob (Customize sheet). */
@Composable
fun ThinSlider(value: Float, onChange: (Float) -> Unit, sc: Float = 1f, modifier: Modifier = Modifier, track: Brush? = null) {
    val cb by androidx.compose.runtime.rememberUpdatedState(onChange)
    val knob = 18.dp * sc
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(26.dp * sc)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    val w = size.width.toFloat()
                    fun set(x: Float) = cb((x / w).coerceIn(0f, 1f))
                    set(down.position.x)
                    while (true) {
                        val ev = awaitPointerEvent()
                        val c = ev.changes.firstOrNull() ?: break
                        if (!c.pressed) break
                        set(c.position.x); c.consume()
                    }
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val full = maxWidth
        val h = if (track != null) 5.dp * sc else 3.dp * sc
        val trackMod = Modifier.fillMaxWidth().height(h).clip(CircleShape)
        if (track != null) Box(trackMod.background(track)) else {
            Box(trackMod.background(Color.White.copy(alpha = 0.16f)))
            Box(Modifier.width(full * value).height(h).clip(CircleShape).background(Color.White.copy(alpha = 0.55f)))
        }
        Box(
            Modifier
                .offset((full - knob) * value)
                .size(knob)
                .shadow(2.dp, CircleShape)
                .background(Color.White, CircleShape),
        )
    }
}

@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .height(34.dp)
            .background(Color(0xFF2C2C2E), RoundedCornerShape(10.dp))
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEachIndexed { i, o ->
            val sel = i == selected
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .then(if (sel) Modifier.shadow(2.dp, RoundedCornerShape(8.dp)).background(Color(0xFF636366), RoundedCornerShape(8.dp)) else Modifier)
                    .tapOnly { onSelect(i) },
                contentAlignment = Alignment.Center,
            ) {
                BasicText(o, style = Ios.footnote.copy(color = Ios.label, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Medium, fontSize = 13.sp), maxLines = 1)
            }
        }
    }
}

@Composable
fun PaddedRow(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) { content() }
}
