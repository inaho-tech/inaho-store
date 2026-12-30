package io.github.inahotech.inahostore

// Adapted from Made of Jelly, source/ui/{MagneticDock,LiquidTabs}.tsx
// Copyright (c) 2026 Minwook Shin. MIT license: res/raw/madeofjelly_license.txt
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import kotlin.math.*

private val give = CubicBezierEasing(.22f,1.56f,.35f,1f)
private val flow = CubicBezierEasing(.2f,1.18f,.36f,1f)

// Taps and accessibility clicks belong to selectable children. Capture horizontal drags only.
private fun Modifier.trackAcross(n: Int, dock: Boolean, point: (Float?) -> Unit, choose: (Int) -> Unit) =
    pointerInput(n) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false,pass = PointerEventPass.Initial)
            fun position(x: Float) = (n*x/size.width - .5f).coerceIn(0f,n-1f)
            if (dock) point(position(down.position.x))
            var dragging = false
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val move = event.changes.firstOrNull { it.id == down.id } ?: break
                    val delta = move.position - down.position
                    if (move.isConsumed || (!dragging && abs(delta.y) > viewConfiguration.touchSlop && abs(delta.y) > abs(delta.x))) break
                    if (abs(delta.x) > 4.dp.toPx()) dragging = true
                    val pos = position(move.position.x)
                    if (dragging) {
                        point(pos)
                        move.consume()
                    }
                    if (!move.pressed) {
                        if (dragging && move.position.y in 0f..size.height.toFloat()) choose(pos.roundToInt())
                        break
                    }
                }
            } finally { point(null) }
        }
    }

@Composable
fun MagneticDock(labels: List<String>, selected: Int, updates: Int, navigate: (Int) -> Unit, backdrop: DockBackdrop?) {
    val n = labels.size
    val current by rememberUpdatedState(navigate)
    var touch by remember { mutableStateOf<Float?>(null) }
    var hover by remember { mutableStateOf<Float?>(null) }
    var focus by remember { mutableStateOf<Float?>(null) }
    val pointer = touch ?: hover ?: focus ?: -5f
    val marker by animateFloatAsState(selected.toFloat(),tween(480,easing = give),label = "dock position")
    val dot = remember { Animatable(1f) }
    val dotHeight = remember { Animatable(1f) }
    LaunchedEffect(selected) {
        dotHeight.snapTo(1f)
        dotHeight.animateTo(1f,keyframes { durationMillis = 440; .8f at 110; 1.25f at 255 })
    }
    LaunchedEffect(selected) {
        dot.snapTo(1f)
        dot.animateTo(1f,keyframes { durationMillis = 440; 3f at 110; .8f at 255 })
    }
    Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(top = 18.dp,bottom = 10.dp,start = 20.dp,end = 20.dp),
        contentAlignment = Alignment.Center) {
        Box(Modifier.widthIn(max = 268.dp).fillMaxWidth()) {
            DockGlass(backdrop)
            Box(Modifier.padding(horizontal = 8.dp,vertical = 7.dp)) {
                Row(Modifier.fillMaxWidth().selectableGroup()
                    .pointerInput(n) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                val p = event.changes.first()
                                if (p.type == PointerType.Mouse) hover = if (event.type == PointerEventType.Exit)
                                    null else n*p.position.x/size.width - .5f
                            }
                        }
                    }
                    .trackAcross(n,true,{ touch = it },{ current(it) })) {
                    labels.forEachIndexed { index,title ->
                        val d = index - pointer
                        val k = exp(-1.52f*d*d)
                        val lift by animateFloatAsState(k,tween(260,easing = CubicBezierEasing(.21f,1.24f,.36f,1f)),label = "lift")
                        val offset by animateFloatAsState(14f*d*k,tween(290,easing = give),label = "magnet")
                        Box(Modifier.weight(1f).height(52.dp)
                            .onFocusChanged { if (it.isFocused) focus = index.toFloat() else if (focus == index.toFloat()) focus = null }
                            .semantics { contentDescription = if (index == 1 && updates > 0) "更新 $updates 件" else title }
                            .selectable(selected == index,role = Role.Tab,interactionSource = null,indication = null,
                                onClick = { current(index) }),contentAlignment = Alignment.Center) {
                            Box(Modifier.graphicsLayer {
                                transformOrigin = TransformOrigin(.5f,.8f)
                                translationX = offset.dp.toPx()
                                translationY = (-12f*lift - 2f).dp.toPx()
                                scaleX = 1f + .33f*lift
                                scaleY = scaleX
                            }) {
                                DestinationIcon(index,selected == index,updates)
                            }
                        }
                    }
                }
                Canvas(Modifier.matchParentSize()) {
                    val r = 2.dp.toPx()
                    val x = (marker+.5f)*size.width/n
                    drawOval(Color.White,Offset(x-r*dot.value,size.height-r*(1+dotHeight.value)),Size(2*r*dot.value,2*r*dotHeight.value))
                }
            }
        }
    }
}

@Composable
fun LiquidTabs(selected: Int, choose: (Int) -> Unit) {
    val labels = listOf("すべて","導入済み","未導入")
    val n = labels.size
    val focus = remember { List(n) { FocusRequester() } }
    val current by rememberUpdatedState(choose)
    var drag by remember { mutableStateOf<Float?>(null) }
    val target = drag ?: selected.toFloat()
    val left by animateFloatAsState(target,
        if (drag == null) tween(440,if (selected > 0) 46 else 0,flow) else snap(),label = "liquid left")
    val right by animateFloatAsState(target,
        if (drag == null) tween(440,if (selected > 0) 0 else 46,flow) else snap(),label = "liquid right")
    val track = RoundedCornerShape(50)
    Row(Modifier.fillMaxWidth().clip(track).background(MaterialTheme.colorScheme.surfaceContainer)
        .selectableGroup().trackAcross(n,false,{ drag = it },{ current(it) })
        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            // Invert the text only where the liquid indicator actually covers it.
            drawRect(InahoBlack.surfaceContainer)
            drawContent()
            val width = size.width/n
            val inset = 4.dp.toPx()
            val start = max(0f,left)*width + inset
            val end = min(n.toFloat(),right+1f)*width - inset
            drawRoundRect(Color.White,Offset(start,inset),Size(max(0f,end-start),size.height-2*inset),
                CornerRadius(size.height/2),blendMode = BlendMode.Difference)
        }) {
        labels.forEachIndexed { i,label ->
            Box(Modifier.weight(1f).heightIn(min = 48.dp).focusRequester(focus[i])
                .onPreviewKeyEvent {
                    if (it.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    val next = when(it.key) {
                        Key.DirectionLeft -> (i+n-1)%n
                        Key.DirectionRight -> (i+1)%n
                        Key.MoveHome -> 0
                        Key.MoveEnd -> n-1
                        else -> return@onPreviewKeyEvent false
                    }
                    focus[next].requestFocus()
                    current(next)
                    true
                }.selectable(target.roundToInt() == i,role = Role.Tab,onClick = { current(i) })
                .padding(vertical = 8.dp),contentAlignment = Alignment.Center) {
                Text(label,color = Color.White,textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelLarge,fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
