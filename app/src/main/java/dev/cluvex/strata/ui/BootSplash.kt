package dev.cluvex.strata.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import dev.cluvex.strata.R
import dev.cluvex.strata.debug.DebugLog
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

object Boot {
    var listed by mutableStateOf(false)
    var done = false
}

/** Covers the app, which loads underneath, until the first folder is listed and frames run smoothly. */
@Composable
fun BootSplash(skip: Boolean, content: @Composable () -> Unit) {
    var visible by remember { mutableStateOf(!skip && !Boot.done) }
    Box(Modifier.fillMaxSize()) {
        content()
        AnimatedVisibility(visible, enter = androidx.compose.animation.EnterTransition.None, exit = fadeOut()) {
            Box(
                Modifier.fillMaxSize().background(colorResource(R.color.strata_seed))
                    // Swallow touches so nothing underneath gets tapped
                    .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } },
                contentAlignment = Alignment.Center,
            ) {
                Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.size(192.dp))
                CircularProgressIndicator(Modifier.offset(y = 140.dp), color = Color.White)
            }
        }
    }
    LaunchedEffect(Unit) {
        if (!visible) return@LaunchedEffect
        val start = System.nanoTime()
        // Never hold the user for more than about 4 seconds
        withTimeoutOrNull(4000) {
            snapshotFlow { Boot.listed }.first { it }
            var smooth = 0
            var last = withFrameNanos { it }
            while (smooth < 10) {
                val now = withFrameNanos { it }
                smooth = if (now - last < 34_000_000) smooth + 1 else 0
                last = now
            }
        }
        DebugLog.d("Splash closed after ${(System.nanoTime() - start) / 1_000_000} ms")
        Boot.done = true
        visible = false
    }
}
