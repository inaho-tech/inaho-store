package io.github.inahotech.inahostore

import android.os.Build
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.*

class DockBackdrop(val content: GraphicsLayer) {
    var origin by mutableStateOf(Offset.Zero)
}

@Composable
fun rememberDockBackdrop(enabled: Boolean): DockBackdrop? {
    if (!enabled || Build.VERSION.SDK_INT < 31) return null
    val layer = rememberGraphicsLayer()
    return remember(layer) { DockBackdrop(layer) }
}

// Record only the scrollable screen, never the dock itself. Reuse its display
// list so that animations and scrolling need no screenshot or bitmap readback.
fun Modifier.dockSource(backdrop: DockBackdrop?): Modifier {
    if (backdrop == null) return this
    return onGloballyPositioned { backdrop.origin = it.positionInRoot() }
        .drawWithContent {
            backdrop.content.record { this@drawWithContent.drawContent() }
            drawLayer(backdrop.content)
        }
}

@Composable
fun BoxScope.DockGlass(backdrop: DockBackdrop?) {
    val glass = rememberGraphicsLayer()
    var position by remember { mutableStateOf(Offset.Zero) }
    val shape = RoundedCornerShape(30.dp)
    val rim = remember {
        Brush.verticalGradient(listOf(Color.White.copy(alpha = .24f),Color.White.copy(alpha = .10f)))
    }
    Spacer(Modifier.matchParentSize()
        .onGloballyPositioned { position = it.positionInRoot() }
        .clip(shape)
        // Shield only the pill from taps. The exposed sides stay scrollable.
        .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } }
        .drawWithCache {
            val radius = 12.dp.toPx()
            val bleed = (radius * 2f).toInt()
            val area = IntSize(size.width.toInt() + 2*bleed,size.height.toInt() + 2*bleed)
            val effect = if (backdrop != null) BlurEffect(radius,radius,TileMode.Clamp) else null
            val tint = Brush.verticalGradient(listOf(Color(0xA02B2B30), Color(0xB01B1B20)))
            onDrawBehind {
                if (backdrop != null) {
                    val offset = position - backdrop.origin
                    glass.renderEffect = effect
                    // Include neighbouring pixels to keep the blur soft at the rim.
                    glass.record(size = area) {
                        drawRect(Color.Black)
                        translate(bleed - offset.x,bleed - offset.y) { drawLayer(backdrop.content) }
                    }
                    translate(-bleed.toFloat(),-bleed.toFloat()) { drawLayer(glass) }
                    drawRect(tint)
                } else {
                    drawRect(Color(0xE5222226))
                }
            }
        }
        .border(1.dp,rim,shape))
}
