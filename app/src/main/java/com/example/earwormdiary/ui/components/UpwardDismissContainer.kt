package com.example.earwormdiary.ui.components

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Stable
class UpwardDismissState {
    var offsetY by mutableFloatStateOf(0f)
        internal set
    internal var dismissed = false

    fun reset() { offsetY = 0f; dismissed = false }
}

/** Only direct, unconsumed upward drags at the list's end move the page. Inertial scroll never closes it. */
@Composable
fun UpwardDismissContainer(state: UpwardDismissState, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val threshold = with(LocalDensity.current) { 80.dp.toPx() }
    val onDismissUpdated by rememberUpdatedState(onDismiss)
    val scope = rememberCoroutineScope()
    var settling by remember { mutableStateOf<Job?>(null) }
    fun release() {
        if (state.dismissed || state.offsetY == 0f || settling?.isActive == true) return
        if (-state.offsetY >= threshold) {
            state.dismissed = true
            onDismissUpdated()
        } else {
            settling = scope.launch {
                animate(state.offsetY, 0f, animationSpec = spring()) { value, _ -> state.offsetY = value }
            }
        }
    }
    val connection = remember(state, threshold) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (state.dismissed || source != NestedScrollSource.UserInput || state.offsetY >= 0f) return Offset.Zero
                settling?.cancel()
                val previous = state.offsetY
                state.offsetY = (previous + available.y).coerceAtMost(0f)
                return Offset(0f, state.offsetY - previous)
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (state.dismissed || source != NestedScrollSource.UserInput || available.y >= 0f) return Offset.Zero
                settling?.cancel()
                state.offsetY += available.y
                return Offset(0f, available.y)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (state.offsetY >= 0f) return Velocity.Zero
                release()
                return Velocity(0f, available.y)
            }
        }
    }
    Box(Modifier.fillMaxSize()
        .nestedScroll(connection)
        .pointerInput(state, threshold) {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Final)
                    if (event.changes.all { !it.pressed }) release()
                }
            }
        }
        .offset { IntOffset(0, state.offsetY.roundToInt()) }
        .background(MaterialTheme.colorScheme.background)
    ) { content() }
}
