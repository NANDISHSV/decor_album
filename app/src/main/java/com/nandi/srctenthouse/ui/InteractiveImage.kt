package com.nandi.srctenthouse.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

private val ImageViewerBackground = Color(0xFF14141F)
private const val MIN_SCALE = 1f
private const val MAX_SCALE = 5f
private const val TWIST_JITTER_THRESHOLD_DEGREES = 4f

@Composable
fun InteractiveImage(
    imageKey: String,
    isActive: Boolean,
    modifier: Modifier = Modifier,
    onScaleChanged: (Float) -> Unit = {},
    content: @Composable (Modifier) -> Unit
) {
    var imageScale by remember(imageKey) { mutableFloatStateOf(1f) }
    var orientationScale by remember(imageKey) { mutableFloatStateOf(1f) }
    var imageOffset by remember(imageKey) { mutableStateOf(Offset.Zero) }
    var imageRotation by remember(imageKey) { mutableFloatStateOf(0f) }
    var snappedOrientation by remember(imageKey) { mutableFloatStateOf(0f) }
    var viewportSize by remember(imageKey) { mutableStateOf(IntSize.Zero) }
    val scaleChanged by rememberUpdatedState(onScaleChanged)
    val snapAnimationScope = rememberCoroutineScope()
    var snapAnimationJob by remember(imageKey) { mutableStateOf<Job?>(null) }
    val rotationAnimator = remember(imageKey) { Animatable(0f) }
    val orientationScaleAnimator = remember(imageKey) { Animatable(1f) }

    LaunchedEffect(imageKey, isActive) {
        snapAnimationJob?.cancel()
        // Orientation is temporary: inactive pager pages return to the neutral view as they leave.
        imageScale = MIN_SCALE
        orientationScale = 1f
        imageOffset = Offset.Zero
        imageRotation = 0f
        snappedOrientation = 0f
        scaleChanged(MIN_SCALE)
    }

    fun effectiveScale(userScale: Float = imageScale, orientationFactor: Float = orientationScale) =
        (userScale * orientationFactor).coerceIn(MIN_SCALE, MAX_SCALE)

    fun publishScale() = scaleChanged(effectiveScale())

    val imageModifier = Modifier
        .fillMaxSize()
        .onSizeChanged { viewportSize = it }
        .pointerInput(imageKey) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                snapAnimationJob?.cancel()
                var previousPositions = emptyMap<PointerId, Offset>()
                var initialTwistAngle: Float? = null
                var twistGestureStarted = false
                do {
                    val event = awaitPointerEvent()
                    val active = event.changes.filter { it.pressed }
                    if (active.isNotEmpty() && (active.size >= 2 || effectiveScale() > MIN_SCALE)) {
                        val prior = active.mapNotNull { change ->
                            previousPositions[change.id]?.let { change.id to it }
                        }.toMap()
                        val priorPositions = active.mapNotNull { prior[it.id] }
                        val priorCenter = if (priorPositions.isNotEmpty()) {
                            priorPositions.reduce { total, position -> total + position } / priorPositions.size.toFloat()
                        } else Offset.Zero
                        val center = active.map { it.position }.reduce { total, position -> total + position } / active.size.toFloat()
                        val pan = if (priorPositions.isNotEmpty()) center - priorCenter else Offset.Zero

                        var zoomChange = 1f
                        var rotationChange = 0f
                        if (active.size >= 2 && priorPositions.size >= 2) {
                            val oldSpan = priorPositions.map { (it - priorCenter).getDistance() }.average().toFloat()
                            val newSpan = active.map { (it.position - center).getDistance() }.average().toFloat()
                            if (oldSpan > 0f) zoomChange = newSpan / oldSpan

                            val first = active[0]
                            val second = active[1]
                            val oldVector = prior[second.id]?.minus(prior[first.id] ?: Offset.Zero)
                            val newVector = second.position - first.position
                            if (oldVector != null && oldVector != Offset.Zero) {
                                val oldAngle = atan2(oldVector.y, oldVector.x)
                                val newAngle = atan2(newVector.y, newVector.x)
                                val frameRotation = Math.toDegrees((newAngle - oldAngle).toDouble()).toFloat()
                                rotationChange = frameRotation
                                if (rotationChange > 180f) rotationChange -= 360f
                                if (rotationChange < -180f) rotationChange += 360f
                                if (!twistGestureStarted) {
                                    val startAngle = initialTwistAngle ?: oldAngle.also { initialTwistAngle = it }
                                    var totalRotation = Math.toDegrees((newAngle - startAngle).toDouble()).toFloat()
                                    if (totalRotation > 180f) totalRotation -= 360f
                                    if (totalRotation < -180f) totalRotation += 360f
                                    // Ignore small angular drift during a pinch until it exceeds the jitter threshold.
                                    if (abs(totalRotation) >= TWIST_JITTER_THRESHOLD_DEGREES) {
                                        twistGestureStarted = true
                                        rotationChange = totalRotation
                                    } else {
                                        rotationChange = 0f
                                    }
                                }
                            }
                        }

                        val oldScale = effectiveScale()
                        val oldRotation = imageRotation
                        val maxUserScale = (MAX_SCALE / orientationScale).coerceAtLeast(MIN_SCALE)
                        val newUserScale = (imageScale * zoomChange).coerceIn(MIN_SCALE, maxUserScale)
                        val newScale = effectiveScale(newUserScale)
                        val newRotation = oldRotation + rotationChange
                        if (newUserScale <= MIN_SCALE && !twistGestureStarted) {
                            // Returning to 1x clears transient zoom and rotation but preserves the selected snap orientation.
                            imageScale = MIN_SCALE
                            imageOffset = Offset.Zero
                            imageRotation = snappedOrientation
                        } else if (active.size >= 2 && priorPositions.size >= 2 &&
                            viewportSize.width > 0 && viewportSize.height > 0
                        ) {
                            val viewportCenter = Offset(viewportSize.width / 2f, viewportSize.height / 2f)
                            val oldRadians = Math.toRadians(oldRotation.toDouble())
                            val newRadians = Math.toRadians(newRotation.toDouble())
                            val oldCos = cos(oldRadians).toFloat()
                            val oldSin = sin(oldRadians).toFloat()
                            val newCos = cos(newRadians).toFloat()
                            val newSin = sin(newRadians).toFloat()
                            // Convert the pinch center into the image's pre-transform coordinates so zoom stays anchored at the fingers.
                            val oldVector = priorCenter - viewportCenter - imageOffset
                            val imagePoint = Offset(
                                x = (oldVector.x * oldCos + oldVector.y * oldSin) / oldScale,
                                y = (-oldVector.x * oldSin + oldVector.y * oldCos) / oldScale
                            )
                            val scaledPoint = Offset(
                                x = newScale * (imagePoint.x * newCos - imagePoint.y * newSin),
                                y = newScale * (imagePoint.x * newSin + imagePoint.y * newCos)
                            )
                            imageOffset = clampImageOffset(center - viewportCenter - scaledPoint, viewportSize, newScale, newRotation)
                            imageScale = newUserScale
                            imageRotation = newRotation
                        } else {
                            imageOffset = clampImageOffset(imageOffset + pan, viewportSize, newScale, newRotation)
                            imageScale = newUserScale
                            imageRotation = newRotation
                        }
                        publishScale()
                        event.changes.forEach { change ->
                            if (change.positionChanged()) change.consume()
                        }
                    }
                    previousPositions = active.associate { it.id to it.position }
                } while (event.changes.any { it.pressed })

                if (twistGestureStarted) {
                    val targetOrientation = nearestOrientation(imageRotation)
                    val targetFactor = if (targetOrientation == 0f || viewportSize.width == 0 || viewportSize.height == 0) {
                        1f
                    } else {
                        // After a quarter turn, compensate for the viewport's aspect ratio so the long edge stays prominent.
                        val aspectFactor = max(viewportSize.width, viewportSize.height).toFloat() /
                            min(viewportSize.width, viewportSize.height).toFloat()
                        min(aspectFactor, MAX_SCALE / imageScale).coerceAtLeast(1f)
                    }
                    snapAnimationJob?.cancel()
                    snapAnimationJob = snapAnimationScope.launch {
                        rotationAnimator.snapTo(imageRotation)
                        orientationScaleAnimator.snapTo(orientationScale)
                        kotlinx.coroutines.coroutineScope {
                            launch {
                                rotationAnimator.animateTo(targetOrientation, animationSpec = tween(220)) {
                                    imageRotation = value
                                }
                            }
                            launch {
                                orientationScaleAnimator.animateTo(targetFactor, animationSpec = tween(220)) {
                                    orientationScale = value
                                    publishScale()
                                }
                            }
                        }
                        snappedOrientation = targetOrientation
                        imageOffset = clampImageOffset(
                            imageOffset,
                            viewportSize,
                            effectiveScale(),
                            imageRotation
                        )
                    }
                }
            }
        }
        .pointerInput(imageKey) {
            detectTapGestures(
                onDoubleTap = {
                    imageScale = MIN_SCALE
                    orientationScale = 1f
                    imageOffset = Offset.Zero
                    imageRotation = 0f
                    snappedOrientation = 0f
                    scaleChanged(MIN_SCALE)
                }
            )
        }
        .semantics {
            customActions = listOf(
                CustomAccessibilityAction("Zoom in") {
                    imageScale = (imageScale * 1.5f).coerceAtMost(MAX_SCALE / orientationScale)
                    publishScale()
                    true
                },
                CustomAccessibilityAction("Zoom out") {
                    imageScale = (imageScale / 1.5f).coerceAtLeast(MIN_SCALE)
                    if (imageScale <= MIN_SCALE) imageOffset = Offset.Zero
                    imageOffset = clampImageOffset(imageOffset, viewportSize, effectiveScale(), imageRotation)
                    publishScale()
                    true
                },
                CustomAccessibilityAction("Reset image") {
                    imageScale = MIN_SCALE
                    orientationScale = 1f
                    imageOffset = Offset.Zero
                    imageRotation = 0f
                    snappedOrientation = 0f
                    scaleChanged(MIN_SCALE)
                    true
                }
            )
        }
        .graphicsLayer {
            val scale = effectiveScale()
            scaleX = scale
            scaleY = scale
            translationX = imageOffset.x
            translationY = imageOffset.y
            rotationZ = imageRotation
        }

    Box(modifier = modifier.background(ImageViewerBackground)) {
        content(imageModifier)
    }
}

private fun nearestOrientation(rotation: Float): Float {
    val targets = listOf(0f, 90f, -90f)
    return targets.minBy { target -> abs(normalizeDegrees(rotation - target)) }
}

private fun normalizeDegrees(angle: Float): Float {
    var normalized = angle % 360f
    if (normalized > 180f) normalized -= 360f
    if (normalized < -180f) normalized += 360f
    return normalized
}

private fun clampImageOffset(offset: Offset, viewport: IntSize, scale: Float, rotation: Float): Offset {
    if (viewport.width == 0 || viewport.height == 0) return Offset.Zero
    val radians = Math.toRadians(rotation.toDouble())
    val cosine = abs(cos(radians)).toFloat()
    val sine = abs(sin(radians)).toFloat()
    val rotatedWidth = (viewport.width * cosine + viewport.height * sine) * scale
    val rotatedHeight = (viewport.width * sine + viewport.height * cosine) * scale
    val maxX = ((rotatedWidth - viewport.width) / 2f).coerceAtLeast(0f)
    val maxY = ((rotatedHeight - viewport.height) / 2f).coerceAtLeast(0f)
    return Offset(offset.x.coerceIn(-maxX, maxX), offset.y.coerceIn(-maxY, maxY))
}
