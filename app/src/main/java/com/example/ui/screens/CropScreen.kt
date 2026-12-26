package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.CropFree
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import com.example.R
import com.example.model.NormalizedPoint
import com.example.model.QuadCorners
import com.example.processing.DocumentProcessor
import com.example.ui.CropState
import com.example.ui.components.GradientPrimaryButton
import com.example.ui.components.ToolActionPill
import com.example.ui.theme.SnapBackground
import com.example.ui.theme.SnapOutline
import com.example.ui.theme.SnapPrimary
import com.example.ui.theme.SnapPrimaryContainer
import com.example.ui.theme.SnapPrimaryDeep
import com.example.ui.theme.SnapSecondary
import com.example.ui.theme.SnapSecondaryContainer
import com.example.ui.theme.SnapSecondaryDeep
import com.example.ui.theme.SnapSurface
import com.example.ui.theme.SnapTextMuted
import com.example.ui.theme.SnapTextPrimary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.hypot
import kotlin.math.min

/**
 * Interactive 4-corner manual perspective crop screen.
 * Users drag any of the four pastel sky-blue handles to match exact paper edges.
 */
@Composable
fun CropScreen(
    cropState: CropState,
    onCornersChange: (QuadCorners) -> Unit,
    onAutoDetect: () -> Unit,
    onFullFrame: () -> Unit,
    onRotate: () -> Unit,
    onApply: () -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(cropState.sourcePath, cropState.rotationDegrees) {
        if (cropState.sourcePath.isNotEmpty()) {
            val loaded = withContext(Dispatchers.IO) {
                val base = DocumentProcessor.loadBitmapWithExif(cropState.sourcePath, 1400) ?: return@withContext null
                if (cropState.rotationDegrees % 360 != 0) {
                    DocumentProcessor.rotateBitmap(base, cropState.rotationDegrees).also {
                        if (it != base) base.recycle()
                    }
                } else base
            }
            // Not recycled by hand: the screen may still be drawing the previous bitmap
            previewBitmap = loaded
        }
    }

    Scaffold(
        containerColor = SnapBackground,
        contentWindowInsets = WindowInsets.safeDrawing
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("crop_back_button")) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "رجوع",
                        tint = SnapTextPrimary
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "ضبط زوايا القص",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = SnapTextPrimary
                    )
                    if (cropState.isAutoDetected) {
                        Surface(
                            shape = CircleShape,
                            color = SnapSecondaryContainer,
                            modifier = Modifier.padding(top = 4.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.crop_edge_detected),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = SnapSecondaryDeep,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp)
                            )
                        }
                    } else {
                        Text(
                            text = stringResource(R.string.crop_edge_manual),
                            style = MaterialTheme.typography.labelSmall,
                            color = SnapPrimaryDeep
                        )
                    }
                }
                Spacer(modifier = Modifier.size(48.dp))
            }

            // Interactive Crop Stage
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                val bmp = previewBitmap
                val density = LocalDensity.current
                val boxW = with(density) { maxWidth.toPx() }
                val boxH = with(density) { maxHeight.toPx() }

                if (bmp != null && boxW > 0f && boxH > 0f) {
                    val scale = min(boxW / bmp.width.toFloat(), boxH / bmp.height.toFloat())
                    val drawW = bmp.width * scale
                    val drawH = bmp.height * scale
                    val offsetX = (boxW - drawW) / 2f
                    val offsetY = (boxH - drawH) / 2f

                    var activeHandle by remember { mutableIntStateOf(-1) }
                    val corners = cropState.corners
                    // Read inside the gesture without restarting it on every movement
                    val latestCorners by androidx.compose.runtime.rememberUpdatedState(corners)

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(drawW, drawH, offsetX, offsetY) {
                                detectDragGestures(
                                    onDragStart = { pos ->
                                        val handles = listOf(
                                            Offset(offsetX + latestCorners.topLeft.x * drawW, offsetY + latestCorners.topLeft.y * drawH),
                                            Offset(offsetX + latestCorners.topRight.x * drawW, offsetY + latestCorners.topRight.y * drawH),
                                            Offset(offsetX + latestCorners.bottomRight.x * drawW, offsetY + latestCorners.bottomRight.y * drawH),
                                            Offset(offsetX + latestCorners.bottomLeft.x * drawW, offsetY + latestCorners.bottomLeft.y * drawH)
                                        )
                                        var bestIdx = -1
                                        var bestDist = 140f // generous touch radius
                                        handles.forEachIndexed { i, h ->
                                            val d = hypot(pos.x - h.x, pos.y - h.y)
                                            if (d < bestDist) {
                                                bestDist = d
                                                bestIdx = i
                                            }
                                        }
                                        activeHandle = bestIdx
                                    },
                                    onDragEnd = { activeHandle = -1 },
                                    onDragCancel = { activeHandle = -1 },
                                    onDrag = { change, _ ->
                                        if (activeHandle !in 0..3) return@detectDragGestures
                                        change.consume()
                                        val nx = ((change.position.x - offsetX) / drawW).coerceIn(0f, 1f)
                                        val ny = ((change.position.y - offsetY) / drawH).coerceIn(0f, 1f)
                                        val pt = NormalizedPoint(nx, ny)
                                        val updated = when (activeHandle) {
                                            0 -> latestCorners.copy(topLeft = pt)
                                            1 -> latestCorners.copy(topRight = pt)
                                            2 -> latestCorners.copy(bottomRight = pt)
                                            else -> latestCorners.copy(bottomLeft = pt)
                                        }
                                        onCornersChange(updated)
                                    }
                                )
                            }
                    ) {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            shadowElevation = 2.dp,
                            color = SnapSurface,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "معاينة القص",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        val imgBmp = remember(bmp) { bmp.asImageBitmap() }
                        val cPrimary = SnapPrimary
                        val cPrimaryDeep = SnapPrimaryDeep
                        val cSecondary = SnapSecondary
                        val cSurface = SnapSurface

                        // Polygon Overlay, Draggable Corner Handles & Precision Magnifier Loupe
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val tl = Offset(offsetX + corners.topLeft.x * drawW, offsetY + corners.topLeft.y * drawH)
                            val tr = Offset(offsetX + corners.topRight.x * drawW, offsetY + corners.topRight.y * drawH)
                            val br = Offset(offsetX + corners.bottomRight.x * drawW, offsetY + corners.bottomRight.y * drawH)
                            val bl = Offset(offsetX + corners.bottomLeft.x * drawW, offsetY + corners.bottomLeft.y * drawH)

                            val quadPath = Path().apply {
                                moveTo(tl.x, tl.y)
                                lineTo(tr.x, tr.y)
                                lineTo(br.x, br.y)
                                lineTo(bl.x, bl.y)
                                close()
                            }

                            // Soft sky-blue translucent fill inside selection
                            drawPath(quadPath, color = cPrimary.copy(alpha = 0.14f))
                            drawPath(quadPath, color = cPrimaryDeep, style = Stroke(width = 5f))

                            // Draw crisp handles with generous touch appearance
                            val screenHandles = listOf(tl, tr, br, bl)
                            screenHandles.forEachIndexed { idx, pt ->
                                val isActive = idx == activeHandle
                                drawCircle(
                                    color = if (isActive) cSecondary else cSurface,
                                    radius = if (isActive) 28f else 22f,
                                    center = pt
                                )
                                drawCircle(
                                    color = cPrimaryDeep,
                                    radius = if (isActive) 28f else 22f,
                                    center = pt,
                                    style = Stroke(width = 5f)
                                )
                                drawCircle(
                                    color = cPrimary,
                                    radius = 9f,
                                    center = pt
                                )
                            }

                            // Precision circular Magnifier Loupe when dragging any corner handle
                            if (activeHandle in 0..3) {
                                val normPt = corners.asList()[activeHandle]
                                val handleScreen = screenHandles[activeHandle]
                                val loupeRadius = 56.dp.toPx()
                                val marginAbove = loupeRadius + 58.dp.toPx()
                                val loupeCenterY = if (handleScreen.y > marginAbove + 12f) {
                                    handleScreen.y - marginAbove
                                } else {
                                    (handleScreen.y + marginAbove).coerceAtMost(size.height - loupeRadius - 8f)
                                }
                                val loupeCenterX = handleScreen.x.coerceIn(
                                    loupeRadius + 10f,
                                    (size.width - loupeRadius - 10f).coerceAtLeast(loupeRadius + 10f)
                                )
                                val loupeCenter = Offset(loupeCenterX, loupeCenterY)

                                drawCircle(
                                    color = Color.Black.copy(alpha = 0.22f),
                                    radius = loupeRadius + 5f,
                                    center = Offset(loupeCenterX, loupeCenterY + 4f)
                                )

                                val loupeCircle = Path().apply {
                                    addOval(
                                        androidx.compose.ui.geometry.Rect(
                                            left = loupeCenterX - loupeRadius,
                                            top = loupeCenterY - loupeRadius,
                                            right = loupeCenterX + loupeRadius,
                                            bottom = loupeCenterY + loupeRadius
                                        )
                                    )
                                }

                                clipPath(loupeCircle) {
                                    drawRect(
                                        color = cSurface,
                                        topLeft = Offset(loupeCenterX - loupeRadius, loupeCenterY - loupeRadius),
                                        size = androidx.compose.ui.geometry.Size(loupeRadius * 2f, loupeRadius * 2f)
                                    )
                                    val srcCenterX = normPt.x * bmp.width
                                    val srcCenterY = normPt.y * bmp.height
                                    val halfPatch = (min(bmp.width, bmp.height) * 0.085f).coerceAtLeast(32f)
                                    val srcLeftF = (srcCenterX - halfPatch).coerceAtLeast(0f)
                                    val srcTopF = (srcCenterY - halfPatch).coerceAtLeast(0f)
                                    val srcRightF = (srcCenterX + halfPatch).coerceAtMost(bmp.width.toFloat())
                                    val srcBottomF = (srcCenterY + halfPatch).coerceAtMost(bmp.height.toFloat())
                                    val srcW = (srcRightF - srcLeftF).roundToInt().coerceAtLeast(1)
                                    val srcH = (srcBottomF - srcTopF).roundToInt().coerceAtLeast(1)
                                    val zoomScale = loupeRadius / halfPatch

                                    val dstLeft = (loupeCenterX + (srcLeftF - srcCenterX) * zoomScale).roundToInt()
                                    val dstTop = (loupeCenterY + (srcTopF - srcCenterY) * zoomScale).roundToInt()
                                    val dstW = (srcW * zoomScale).roundToInt().coerceAtLeast(1)
                                    val dstH = (srcH * zoomScale).roundToInt().coerceAtLeast(1)

                                    drawImage(
                                        image = imgBmp,
                                        srcOffset = IntOffset(srcLeftF.roundToInt(), srcTopF.roundToInt()),
                                        srcSize = IntSize(srcW, srcH),
                                        dstOffset = IntOffset(dstLeft, dstTop),
                                        dstSize = IntSize(dstW, dstH)
                                    )

                                    val ch = 22f
                                    drawLine(cPrimaryDeep, Offset(loupeCenterX - ch, loupeCenterY), Offset(loupeCenterX + ch, loupeCenterY), strokeWidth = 3f)
                                    drawLine(cPrimaryDeep, Offset(loupeCenterX, loupeCenterY - ch), Offset(loupeCenterX, loupeCenterY + ch), strokeWidth = 3f)
                                    drawCircle(cSecondary, radius = 5f, center = loupeCenter)
                                }

                                drawCircle(
                                    color = cSurface,
                                    radius = loupeRadius,
                                    center = loupeCenter,
                                    style = Stroke(width = 7f)
                                )
                                drawCircle(
                                    color = cPrimaryDeep,
                                    radius = loupeRadius + 2f,
                                    center = loupeCenter,
                                    style = Stroke(width = 3.5f)
                                )
                            }
                        }
                    }
                }
            }

            // Bottom Tools & Apply Button
            Surface(
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = SnapSurface,
                border = BorderStroke(1.dp, SnapOutline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ToolActionPill(
                            icon = Icons.Outlined.AutoFixHigh,
                            label = stringResource(R.string.action_auto_detect),
                            onClick = onAutoDetect,
                            containerColor = SnapPrimaryContainer,
                            contentColor = SnapPrimaryDeep,
                            borderColor = SnapPrimary,
                            modifier = Modifier.weight(1f),
                            testTag = "crop_auto_detect_button"
                        )
                        ToolActionPill(
                            icon = Icons.Outlined.CropFree,
                            label = "كامل",
                            onClick = onFullFrame,
                            modifier = Modifier.weight(0.75f),
                            testTag = "crop_full_button"
                        )
                        Surface(
                            onClick = onRotate,
                            shape = RoundedCornerShape(18.dp),
                            color = SnapSurface,
                            border = BorderStroke(1.dp, SnapOutline),
                            modifier = Modifier
                                .size(52.dp)
                                .testTag("crop_rotate_button")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.RotateRight,
                                    contentDescription = stringResource(R.string.action_rotate),
                                    tint = SnapTextPrimary
                                )
                            }
                        }
                    }

                    Text(
                        text = stringResource(R.string.crop_enhance_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = SnapTextMuted,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )

                    GradientPrimaryButton(
                        text = stringResource(R.string.action_apply_crop),
                        icon = Icons.Rounded.Check,
                        onClick = onApply,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "crop_apply_button"
                    )
                }
            }
        }
    }
}
