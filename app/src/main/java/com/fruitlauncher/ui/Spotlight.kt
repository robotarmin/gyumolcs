package com.fruitlauncher.ui

import com.fruitlauncher.tr
import com.fruitlauncher.trf
import android.app.SearchManager
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fruitlauncher.data.AppInfo
import com.fruitlauncher.glass.GlassKind
import com.fruitlauncher.glass.glass
import kotlinx.coroutines.delay
import java.text.DecimalFormat
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts

@Composable
fun SpotlightOverlay(l: Launcher, m: GridMetrics) {
    AnimatedVisibility(
        l.spotlightOpen,
        enter = fadeIn(tween(200)) + slideInVertically(tween(260)) { it / 10 },
        exit = fadeOut(tween(160)) + slideOutVertically(tween(200)) { it / 12 },
    ) {
        var q by remember { mutableStateOf("") }
        val fr = remember { FocusRequester() }
        LaunchedEffect(Unit) { delay(80); runCatching { fr.requestFocus() } }
        DisposableEffect(Unit) { onDispose { l.activity.hideKeyboard() } }
        val apps = l.repo.apps
        val results = remember(apps, q) { rank(apps, q) }
        val calc = remember(q) { Calc.eval(q) }
        val close = { l.spotlightOpen = false }
        val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
            r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { q = it }
        }
        val mic = {
            val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH)
            runCatching { voice.launch(i) }
            Unit
        }

        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.18f)).tapOnly(close))
            Column(Modifier.fillMaxSize().imePadding().navigationBarsPadding().padding(top = m.topInset + 12.dp, bottom = 10.dp * m.scale)) {
                LazyColumn(
                    Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    // iOS 26 shows nothing above the field until you type
                    if (q.isNotBlank()) {
                        if (calc != null) item {
                            Card {
                                Column(Modifier.padding(16.dp)) {
                                    BasicText(q.trim(), style = Ios.footnote.copy(color = cardInk(LocalDark.current).copy(alpha = 0.6f)))
                                    BasicText("= $calc", style = Ios.title1.copy(color = cardInk(LocalDark.current)))
                                }
                            }
                        }
                        results.firstOrNull()?.let { top ->
                            item { SectionTitle(tr("Top Hit")) }
                            item { Card { AppRow(l, top) } }
                        }
                        if (results.size > 1) {
                            item { SectionTitle(tr("Apps")) }
                            item { AppGridCard(l, m, results.drop(1).take(8)) }
                        }
                        item { SectionTitle(tr("Search")) }
                        item {
                            Card {
                                Column {
                                    ActionRow(G.Search, trf("Search Web for “%s”", q.trim())) { webSearch(l, q); close() }
                                    Box(Modifier.padding(start = 52.dp).fillMaxWidth().height(0.5.dp).background(Ios.separator(LocalDark.current)))
                                    ActionRow(G.Plus, tr("Search in Play Store")) {
                                        l.activity.safeStart(Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=" + Uri.encode(q.trim()))))
                                        close()
                                    }
                                }
                            }
                        }
                    }
                }
                Row(Modifier.padding(horizontal = 8.dp * m.scale), verticalAlignment = Alignment.CenterVertically) {
                    SearchField(q, { q = it }, tr("Search"), fr, Modifier.weight(1f), height = 46.dp * m.scale, onMic = mic, sc = m.scale) {
                        val top = results.firstOrNull()
                        if (q.isNotBlank() && top != null) l.launch(top, null) else if (q.isNotBlank()) { webSearch(l, q); close() }
                    }
                }
            }
        }
    }
}

private fun webSearch(l: Launcher, q: String) {
    val a = l.activity
    val i = Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, q.trim())
    if (!a.safeStart(i)) a.safeStart(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(q.trim()))))
}

@Composable
private fun SectionTitle(t: String) {
    BasicText(t, Modifier.padding(start = 4.dp), style = Ios.headline.copy(color = Color.White, fontSize = 17.sp, shadow = Ios.iconLabel.shadow))
}

@Composable
private fun cardInk(dark: Boolean) = if (dark) Color.White else Color(0xFF1C1C1E)

@Composable
private fun Card(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth().glass(26.dp, GlassKind.Regular)) { content() }
}

@Composable
private fun AppGridCard(l: Launcher, m: GridMetrics, apps: List<AppInfo>) {
    if (apps.isEmpty()) return
    Card {
        Column(Modifier.padding(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            apps.chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    for (i in 0 until 4) {
                        val app = row.getOrNull(i)
                        Column(Modifier.width(78.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            if (app != null) {
                                val coords = remember { mutableStateOf<LayoutCoordinates?>(null) }
                                IconImage(app, m.icon * 0.95f, Modifier.onPlaced { coords.value = it }.tapOnly { l.launch(app, coords.value.windowRect()) })
                                Spacer(Modifier.height(5.dp))
                                IconLabel(app.label, 76.dp, color = cardInk(LocalDark.current))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppRow(l: Launcher, app: AppInfo) {
    val coords = remember { mutableStateOf<LayoutCoordinates?>(null) }
    Row(
        Modifier.fillMaxWidth().tapOnly { l.launch(app, coords.value.windowRect()) }.padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconImage(app, 48.dp, Modifier.onPlaced { coords.value = it })
        Spacer(Modifier.width(14.dp))
        Column {
            val ink = cardInk(LocalDark.current)
            BasicText(app.label, style = Ios.headline.copy(color = ink, fontSize = 17.sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicText(if (app.isWork) tr("Work App") else tr("App"), style = Ios.footnote.copy(color = ink.copy(alpha = 0.6f)))
        }
    }
}

@Composable
private fun ActionRow(g: G, text: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(50.dp).tapOnly(onClick).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(26.dp).background(Ios.blue, androidx.compose.foundation.shape.CircleShape), contentAlignment = Alignment.Center) {
            Glyph(g, Color.White, 15.dp, stroke = 2.4f)
        }
        Spacer(Modifier.width(12.dp))
        BasicText(text, style = Ios.body.copy(color = cardInk(LocalDark.current), fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Tiny arithmetic evaluator for Spotlight ("12*(3+4)/2"). */
object Calc {
    fun eval(input: String): String? {
        val s = input.replace(" ", "").replace('×', '*').replace('÷', '/').replace(',', '.')
        if (s.isEmpty() || s.none { it in "+-*/^%" } || s.any { it !in "0123456789.+-*/()^%" }) return null
        return runCatching {
            val p = Parser(s)
            val v = p.expr()
            if (p.i != s.length || v.isNaN() || v.isInfinite()) null else DecimalFormat("#,##0.##########").format(v)
        }.getOrNull()
    }

    private class Parser(val s: String) {
        var i = 0
        fun expr(): Double {
            var v = term()
            while (i < s.length && (s[i] == '+' || s[i] == '-')) { val op = s[i++]; val r = term(); v = if (op == '+') v + r else v - r }
            return v
        }
        fun term(): Double {
            var v = power()
            while (i < s.length && (s[i] == '*' || s[i] == '/' || s[i] == '%')) {
                val op = s[i++]; val r = power()
                v = when (op) { '*' -> v * r; '/' -> v / r; else -> v % r }
            }
            return v
        }
        fun power(): Double {
            val b = unary()
            if (i < s.length && s[i] == '^') { i++; return Math.pow(b, power()) }
            return b
        }
        fun unary(): Double = if (i < s.length && s[i] == '-') { i++; -unary() } else atom()
        fun atom(): Double {
            if (s[i] == '(') { i++; val v = expr(); require(s[i] == ')'); i++; return v }
            val st = i
            while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
            return s.substring(st, i).toDouble()
        }
    }
}
