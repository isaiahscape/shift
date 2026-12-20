/*
 * Copyright 2023 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package app.shift.player.ui.player.sheet

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import app.shift.player.ui.components.PlayerQueueBridge
import app.shift.player.ui.theme.LocalAppMotionScheme
import app.shift.player.ui.theme.PlayerTheme
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.launch

/**
 * The sheet Now Playing and its playlist picker live in: material3 1.3.1's `ModalBottomSheet`, kept in
 * the app so the player opens, drags and closes as it always has whatever
 * Material the rest of the app is drawn with.
 *
 * Later versions changed what the player is built on. They feed the sheet's
 * offset to its content as a consumed inset, so a player pulled down slid its
 * header about under the status bar and laid itself out again on every frame;
 * they stopped lifting the sheet over the keyboard; they settle on springs
 * rather than the 300 ms `guardSheetFromContentTouches` was written against;
 * and their window has no exit animation to give back (see
 * [app.shift.player.ui.player.PlayerSheetMotion.attachWindow]).
 *
 * Everything inside is drawn in [PlayerTheme].
 *
 * Left out, because the player uses none of it: the half-open position, the
 * drag handle, content insets and tonal elevation.
 *
 * @param dismissOnBack whether a back press hides the sheet by itself. Off when
 * the caller handles back.
 * @param maxWidth how wide the sheet may get before it is centred instead.
 */
@Composable
fun PlayerSheet(
    onDismissRequest: () -> Unit,
    state: PlayerSheetState,
    shape: Shape,
    containerColor: Color,
    scrimColor: Color,
    dismissOnBack: Boolean,
    maxWidth: Dp = Dp.Unspecified,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    val animateToDismiss: () -> Unit = {
        if (state.draggable.confirmValueChange(PlayerSheetValue.Hidden)) {
            scope
                .launch { state.hide() }
                .invokeOnCompletion { if (!state.isVisible) onDismissRequest() }
        }
    }
    val settleToDismiss: (velocity: Float) -> Unit = {
        scope
            .launch { state.settle(it) }
            .invokeOnCompletion { if (!state.isVisible) onDismissRequest() }
    }
    val predictiveBackProgress = remember { Animatable(initialValue = 0f) }
    val appMotion = LocalAppMotionScheme.current
    androidx.compose.runtime.SideEffect {
        PlayerQueueBridge.appMotionScheme = appMotion
    }

    PlayerSheetDialog(
        dismissOnBack = dismissOnBack,
        onDismissRequest = {
            scope.launch { state.hide() }.invokeOnCompletion { onDismissRequest() }
        },
        predictiveBackProgress = predictiveBackProgress,
    ) {
        PlayerTheme {
            Box(Modifier.fillMaxSize().imePadding().semantics { isTraversalGroup = true }) {
                Scrim(
                    color = scrimColor,
                    onDismissRequest = animateToDismiss,
                    visible = state.targetValue != PlayerSheetValue.Hidden,
                )
                PlayerSheetContent(
                    predictiveBackProgress = predictiveBackProgress,
                    settleToDismiss = settleToDismiss,
                    state = state,
                    shape = shape,
                    containerColor = containerColor,
                    maxWidth = maxWidth,
                    content = content,
                )
            }
        }
    }
    if (state.hasExpandedState) {
        LaunchedEffect(state) { state.show() }
    }
}

@Composable
private fun BoxScope.PlayerSheetContent(
    predictiveBackProgress: Animatable<Float, AnimationVector1D>,
    settleToDismiss: (velocity: Float) -> Unit,
    state: PlayerSheetState,
    shape: Shape,
    containerColor: Color,
    maxWidth: Dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val sheetPaneTitle =
        stringResource(androidx.compose.material3.R.string.m3c_bottom_sheet_pane_title)

    Surface(
        modifier = Modifier
            .align(Alignment.TopCenter)
            .widthIn(max = maxWidth)
            .fillMaxWidth()
            .nestedScroll(remember(state) { playerSheetNestedScroll(state, settleToDismiss) })
            .draggableAnchors(state.draggable, Orientation.Vertical) { sheetSize, constraints ->
                val fullHeight = constraints.maxHeight.toFloat()
                val newAnchors = DraggableAnchors {
                    PlayerSheetValue.Hidden at fullHeight
                    if (sheetSize.height != 0) {
                        PlayerSheetValue.Expanded at max(0f, fullHeight - sheetSize.height)
                    }
                }
                val newTarget = when (state.draggable.targetValue) {
                    PlayerSheetValue.Hidden -> PlayerSheetValue.Hidden
                    PlayerSheetValue.Expanded ->
                        if (newAnchors.hasAnchorFor(PlayerSheetValue.Expanded)) {
                            PlayerSheetValue.Expanded
                        } else {
                            PlayerSheetValue.Hidden
                        }
                }
                newAnchors to newTarget
            }
            .draggable(
                state = state.draggable.draggableState,
                orientation = Orientation.Vertical,
                enabled = state.isVisible,
                startDragImmediately = state.draggable.isAnimationRunning,
                onDragStopped = { settleToDismiss(it) },
            )
            .semantics {
                paneTitle = sheetPaneTitle
                traversalIndex = 0f
            }
            .graphicsLayer {
                val sheetOffset = state.draggable.offset
                val sheetHeight = size.height
                if (!sheetOffset.isNaN() && !sheetHeight.isNaN() && sheetHeight != 0f) {
                    val progress = predictiveBackProgress.value
                    scaleX = predictiveBackScaleX(progress)
                    scaleY = predictiveBackScaleY(progress)
                    transformOrigin = TransformOrigin(0.5f, (sheetOffset + sheetHeight) / sheetHeight)
                }
            },
        shape = shape,
        color = containerColor,
        contentColor = contentColorFor(containerColor),
    ) {
        Column(
            Modifier.fillMaxWidth().graphicsLayer {
                val progress = predictiveBackProgress.value
                val scaleX = predictiveBackScaleX(progress)
                val sheetScaleY = predictiveBackScaleY(progress)
                // Keeps the content's own proportions inside a sheet scaled unevenly.
                scaleY = if (sheetScaleY != 0f) scaleX / sheetScaleY else 1f
                transformOrigin = PredictiveBackChildTransformOrigin
            },
        ) {
            content()
        }
    }
}

private fun GraphicsLayerScope.predictiveBackScaleX(progress: Float): Float {
    val width = size.width
    return if (width.isNaN() || width == 0f) {
        1f
    } else {
        1f - lerp(0f, min(PredictiveBackMaxScaleXDistance.toPx(), width), progress) / width
    }
}

private fun GraphicsLayerScope.predictiveBackScaleY(progress: Float): Float {
    val height = size.height
    return if (height.isNaN() || height == 0f) {
        1f
    } else {
        1f - lerp(0f, min(PredictiveBackMaxScaleYDistance.toPx(), height), progress) / height
    }
}

@Composable
private fun Scrim(color: Color, onDismissRequest: () -> Unit, visible: Boolean) {
    if (!color.isSpecified) return
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = TweenSpec(),
        label = "playerSheetScrim",
    )
    val closeSheet = stringResource(androidx.compose.ui.R.string.close_sheet)
    val dismissSheet = if (visible) {
        Modifier
            .pointerInput(onDismissRequest) { detectTapGestures { onDismissRequest() } }
            .semantics(mergeDescendants = true) {
                traversalIndex = 1f
                contentDescription = closeSheet
                onClick {
                    onDismissRequest()
                    true
                }
            }
    } else {
        Modifier
    }
    Canvas(Modifier.fillMaxSize().then(dismissSheet)) {
        drawRect(color = color, alpha = alpha.coerceIn(0f, 1f))
    }
}

/** The dim material3 1.3.1 put behind a sheet. */
val playerSheetScrimColor: Color
    @Composable get() = MaterialTheme.colorScheme.scrim.copy(alpha = 0.32f)

private val PredictiveBackMaxScaleXDistance = 48.dp
private val PredictiveBackMaxScaleYDistance = 24.dp
private val PredictiveBackChildTransformOrigin = TransformOrigin(0.5f, 0f)
