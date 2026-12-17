package com.bazaku.wallchanger.ui

import android.net.Uri
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import com.bazaku.wallchanger.data.WallpaperPosition
import com.bazaku.wallchanger.wallpaper.WallpaperFraming

@Composable
internal fun FramedWallpaperImage(
    imageUri: Uri,
    position: WallpaperPosition,
    modifier: Modifier = Modifier,
    alpha: Float = 1f,
    onPositionChange: (((WallpaperPosition) -> WallpaperPosition) -> Unit)? = null,
) {
    var imageSize by remember(imageUri) { mutableStateOf(Size.Zero) }
    val latestOnPositionChange by rememberUpdatedState(onPositionChange)
    val editable = onPositionChange != null

    Box(
        modifier.clipToBounds().then(
            if (editable) {
                Modifier.pointerInput(imageUri) {
                    detectTransformGestures { centroid, pan, zoom, rotation ->
                        if (imageSize.isEmpty() || size.width == 0 || size.height == 0) {
                            return@detectTransformGestures
                        }
                        val frame = Size(size.width.toFloat(), size.height.toFloat())
                        latestOnPositionChange?.invoke { current ->
                            val anchor = WallpaperFraming(imageSize, frame, current).imagePoint(centroid)
                            val transformed = current.copy(
                                zoom = current.zoom * zoom,
                                rotationDegrees = current.rotationDegrees + rotation,
                            ).clamped()
                            val focal = WallpaperFraming(imageSize, frame, transformed)
                                .focalFor(anchor, centroid + pan)
                            transformed.copy(focalX = focal.x, focalY = focal.y)
                        }
                    }
                }
            } else {
                Modifier
            },
        ),
    ) {
        val useFraming = editable || position.isTransformed
        AsyncImage(
            model = imageUri,
            contentDescription = null,
            contentScale = if (useFraming) ContentScale.Fit else ContentScale.Crop,
            alignment = if (useFraming) AbsoluteAlignment.TopLeft else WallpaperPositionAlignment(position),
            alpha = alpha,
            onSuccess = { state ->
                val intrinsic = state.painter.intrinsicSize
                if (intrinsic.isSpecified && !intrinsic.isEmpty()) imageSize = intrinsic
            },
            modifier = Modifier.matchParentSize().drawWithContent {
                if (!useFraming || imageSize.isEmpty() || size.isEmpty()) {
                    drawContent()
                } else {
                    val framing = WallpaperFraming(imageSize, size, position)
                    val fit = ContentScale.Fit.computeScaleFactor(imageSize, size).scaleX
                    withTransform({
                        translate(framing.origin.x, framing.origin.y)
                        rotate(position.rotationDegrees, pivot = Offset.Zero)
                        scale(framing.scale / fit, framing.scale / fit, pivot = Offset.Zero)
                    }) {
                        this@drawWithContent.drawContent()
                    }
                }
            },
        )
    }
}
