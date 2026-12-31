package io.github.inahotech.inahostore

import android.content.res.Resources
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.core.graphics.PathParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

private class Layer(input: DataInputStream, paths: Array<Path>) {
    private val matrix = with(input) {
        val a = readFloat()
        val b = readFloat()
        val c = readFloat()
        val d = readFloat()
        Matrix().apply { setValues(floatArrayOf(a,c,readFloat(),b,d,readFloat(),0f,0f,1f)) }
    }
    private val fill = input.readInt()
    private val stroke = input.readInt()
    private val width = input.readFloat()
    private val flags = input.readInt()
    private val path = with(input) {
        when (readInt()) {
            0 -> paths[readFloat().toInt()]
            1 -> Path().apply { addCircle(readFloat(),readFloat(),readFloat(),Path.Direction.CW) }
            2 -> {
                val x = readFloat()
                val y = readFloat()
                val w = readFloat()
                val h = readFloat()
                val r = readFloat()
                Path().apply { addRoundRect(x,y,x+w,y+h,r,r,Path.Direction.CW) }
            }
            else -> error("Unsupported Jelly shape")
        }
    }
    fun draw(canvas: android.graphics.Canvas, paint: Paint, tint: Int?) {
        val save = canvas.save()
        canvas.concat(matrix)
        if (fill ushr 24 != 0) {
            paint.style = Paint.Style.FILL
            paint.color = tinted(fill,tint)
            canvas.drawPath(path,paint)
        }
        if (stroke ushr 24 != 0) {
            paint.style = Paint.Style.STROKE
            paint.color = tinted(stroke,tint)
            paint.strokeWidth = width
            paint.strokeCap = if (flags and 1 != 0) Paint.Cap.ROUND else Paint.Cap.BUTT
            paint.strokeJoin = if (flags and 2 != 0) Paint.Join.ROUND else Paint.Join.MITER
            canvas.drawPath(path,paint)
        }
        canvas.restoreToCount(save)
    }
    private fun tinted(color: Int, tint: Int?) = if (tint == null) color else
        (((color ushr 24) * (tint ushr 24) / 255) shl 24) or (tint and 0xffffff)
}

// Binary layout matches scripts/jelly-frames.mjs. Paths are shared across frames.
private class Clip(input: DataInputStream) {
    val fps = input.readInt()
    val split = input.readInt()
    private val count = input.readInt()
    private val paths = Array(input.readInt()) {
        PathParser.createPathFromPathData(String(ByteArray(input.readInt()).also(input::readFully),Charsets.UTF_8))
    }
    val frames = Array(count) { Array(input.readInt()) { Layer(input,paths) } }
}

private val clips = ConcurrentHashMap<Int,Clip>()

private fun loadClip(resources: Resources, icon: Int) = clips.computeIfAbsent(icon) {
    val name = resources.getResourceEntryName(icon).removePrefix("j_")
    DataInputStream(resources.assets.open("jelly/$name.bin").buffered()).use { Clip(it) }
}

@Composable
internal fun JellyFrames(icon: Int, description: String?, active: Boolean, tint: Color?,
                         modifier: Modifier, fallback: @Composable () -> Unit) = key(icon) {
    val resources = LocalResources.current
    val data by produceState(clips[icon]) {
        if (value == null) value = withContext(Dispatchers.IO) { loadClip(resources,icon) }
    }
    val clip = data
    if (clip == null && (icon == R.raw.j_toggle || icon == R.raw.j_sort)) {
        androidx.compose.foundation.layout.Spacer(modifier)
    } else if (clip == null) {
        fallback()
    } else {
        PlayJelly(icon,clip,active,tint,description,modifier)
    }
}

@Composable
private fun PlayJelly(icon: Int, clip: Clip, active: Boolean, tint: Color?, description: String?, modifier: Modifier) {
    val toggle = icon == R.raw.j_toggle
    val latched = clip.split < clip.frames.lastIndex
    val frame = remember { Animatable(if (latched && active) clip.split.toFloat() else 0f) }
    val track by androidx.compose.animation.animateColorAsState(
        if (toggle && active) Color(0xFF56565E) else Color(0xFF22CA91),tween(245),label = "toggle track")
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    LaunchedEffect(active) {
        val last = clip.frames.lastIndex
        if (!latched) {
            // A new effect cancels the old animation at its current frame. Finish
            // the one-shot motion even if focus or tab selection changed mid-play.
            if (active) frame.snapTo(0f)
            if (active || frame.value > 0f) {
                val remaining = (last-frame.value)*1000/clip.fps
                frame.animateTo(last.toFloat(),tween(remaining.roundToInt(),easing = LinearEasing))
            }
        } else {
            // Reverse from the current pose if a second tap interrupts playback.
            val target = when {
                active -> clip.split
                frame.value >= clip.split -> last
                else -> 0
            }
            val distance = kotlin.math.abs(target-frame.value)
            if (distance > 0f) frame.animateTo(target.toFloat(),
                tween((distance*1000/clip.fps).roundToInt(),easing = LinearEasing))
            if (!active) frame.snapTo(0f)
        }
    }
    Canvas(modifier.semantics { if (description != null) contentDescription = description }) {
        val canvas = drawContext.canvas.nativeCanvas
        val save = canvas.save()
        val scale = size.minDimension/24f
        canvas.translate(center.x,center.y)
        canvas.scale(scale,scale)
        for ((index,layer) in clip.frames[frame.value.roundToInt()].withIndex()) {
            layer.draw(canvas,paint,if (toggle && index == 0) track.toArgb() else tint?.toArgb())
        }
        canvas.restoreToCount(save)
    }
}
