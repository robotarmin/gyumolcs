package com.fruitlauncher.ui

import com.fruitlauncher.tr
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.fruitlauncher.glass.Wallpapers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext

/**
 * iOS 26 Home Screen wallpaper editor: the live Home Screen shrinks into a phone frame (see
 * LauncherRoot), Cancel / Done at the top and Photo | Blur at the bottom. A picked photo becomes the
 * system home + lock wallpaper on Done; Blur only blurs the Home Screen.
 */
@Composable
fun WallpaperEditor(l: Launcher, m: GridMetrics) {
    val d = l.wallDraft ?: return
    val a = l.activity
    val sc = m.scale
    val nav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    // Rebuild the preview (and what the glass samples) when a photo is picked.
    LaunchedEffect(d) {
        snapshotFlow { d.photo }.collectLatest { photo ->
            val prepared = photo?.let { withContext(Dispatchers.Default) { Wallpapers.prepare(it) } }
            d.bitmap = photo
            d.prepared = prepared
            val shown = prepared ?: d.before
            l.wallOverride = shown
            if (shown != null) l.glass.wallpaper = shown
        }
    }
    // iOS hides the status bar in the editor
    DisposableEffect(Unit) {
        val c = WindowInsetsControllerCompat(a.window, a.window.decorView)
        c.hide(WindowInsetsCompat.Type.statusBars())
        onDispose { c.show(WindowInsetsCompat.Type.statusBars()) }
    }

    Box(Modifier.fillMaxSize().tapOnly { }) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp * sc, end = 16.dp * sc, top = 16.dp * sc),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            EditorPill(tr("Cancel"), sc) { l.closeWallpaperEditor(apply = false) }
            EditorPill(tr("Done"), sc) { l.closeWallpaperEditor(apply = true) }
        }
        if (!Wallpapers.canReadSystem()) {
            Box(Modifier.align(Alignment.TopCenter).padding(top = 60.dp * sc)) {
                EditorPill(tr("Allow Wallpaper Access"), sc, small = true) { a.requestWallpaperAccess() }
            }
        }

        val photoThumb = remember(d.photo) { d.photo?.asImageBitmap() }
        Row(
            Modifier.align(Alignment.BottomCenter).padding(bottom = nav + 22.dp * sc),
            verticalAlignment = Alignment.Top,
        ) {
            WallOption(
                tr("Photo"), d.photo != null, sc,
                onClick = { a.pickPhoto { bmp -> if (bmp != null && l.wallDraft === d) d.photo = bmp } },
            ) {
                if (photoThumb != null) ThumbImage(photoThumb)
                else Box(Modifier.fillMaxSize().background(Color(0xFF3A3A3C)), contentAlignment = Alignment.Center) {
                    Glyph(G.Photo, Color.White, 22.dp * sc, stroke = 1.9f)
                }
            }
            // divider between the photo and the Blur toggle
            Box(Modifier.padding(horizontal = 10.dp * sc).padding(top = 3.dp * sc).size(2.dp * sc, 38.dp * sc).background(Color.White.copy(alpha = 0.45f), CircleShape))
            WallOption(tr("Blur"), false, sc, onClick = { d.blur = !d.blur }) {
                Box(
                    Modifier.fillMaxSize().background(if (d.blur) Color.White else Color(0xFF3A3A3C)),
                    contentAlignment = Alignment.Center,
                ) { Glyph(G.Drop, if (d.blur) Color.Black else Color.White, 18.dp * sc) }
            }
        }
    }
}

@Composable
private fun ThumbImage(img: ImageBitmap) {
    Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
}

@Composable
private fun EditorPill(text: String, sc: Float, small: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier
            .height((if (small) 30.dp else 34.dp) * sc)
            .background(Color(0xFF2C2C2E), CircleShape)
            .tapOnly(onClick)
            .padding(horizontal = 13.dp * sc),
        contentAlignment = Alignment.Center,
    ) {
        BasicText(
            text,
            style = Ios.body.copy(color = Color.White, fontSize = (if (small) 14.sp else 17.sp) * sc, fontWeight = FontWeight.SemiBold),
        )
    }
}

@Composable
private fun WallOption(label: String, selected: Boolean, sc: Float, onClick: () -> Unit, content: @Composable () -> Unit) {
    Column(Modifier.width(57.dp * sc).tapOnly(onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(44.dp * sc)
                .then(if (selected) Modifier.border(2.5.dp * sc, Color.White, CircleShape) else Modifier)
                .padding(if (selected) 4.dp * sc else 2.dp * sc)
                .clip(CircleShape),
        ) { content() }
        Spacer(Modifier.height(6.dp * sc))
        BasicText(label, style = Ios.footnote.copy(color = Color.White, fontSize = 12.5.sp * sc, fontWeight = FontWeight.SemiBold), maxLines = 1)
    }
}
