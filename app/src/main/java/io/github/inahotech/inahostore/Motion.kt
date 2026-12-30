package io.github.inahotech.inahostore

import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.delay

val InahoBlack = darkColorScheme(
    primary = Color.White, onPrimary = Color.Black,
    primaryContainer = Color(0xFF303033), onPrimaryContainer = Color.White,
    secondary = Color(0xFFE6E6E8), onSecondary = Color.Black,
    secondaryContainer = Color(0xFF303033), onSecondaryContainer = Color.White,
    tertiary = Color(0xFF77E6BE), onTertiary = Color.Black,
    background = Color.Black, onBackground = Color.White,
    surface = Color.Black, onSurface = Color(0xFFF7F7F8),
    surfaceVariant = Color(0xFF29292B), onSurfaceVariant = Color(0xFFB6B6BC),
    surfaceContainerLowest = Color.Black, surfaceContainerLow = Color(0xFF101011),
    surfaceContainer = Color(0xFF18181A), surfaceContainerHigh = Color(0xFF222225),
    surfaceContainerHighest = Color(0xFF303034), surfaceTint = Color.Transparent,
    outlineVariant = Color(0xFF343437), outline = Color(0xFF949498),
    inverseSurface = Color(0xFFF3F3F5), inverseOnSurface = Color.Black, inversePrimary = Color.Black
)

@Composable
fun Jelly(icon: Int, description: String? = null, size: Int = 26, active: Boolean = true,
          angle: Float = 0f, spin: Boolean = false, tint: Color? = null) {
    val tilt by animateFloatAsState(angle, spring(.78f,500f),label = "direction")
    val rotation = remember(icon) { Animatable(0f) }
    val running by rememberUpdatedState(spin)
    LaunchedEffect(icon,spin) {
        if (spin) {
            while (running) {
                val start = withFrameMillis { it }
                rotation.animateTo(360f,tween(760,easing = LinearEasing))
                rotation.snapTo(0f)
                // Avoid a busy loop when the platform suppresses animation.
                if (withFrameMillis { it } - start < 100) delay(700)
            }
        } else if (rotation.value > 0f) {
            rotation.animateTo(360f,tween(350,easing = LinearOutSlowInEasing))
            rotation.snapTo(0f)
        }
    }
    val modifier = Modifier.size(size.dp).graphicsLayer { rotationZ = tilt + rotation.value }
    JellyFrames(icon,description,active,tint,modifier) {
        AsyncImage(icon,description,modifier,contentScale = ContentScale.Fit,
            colorFilter = tint?.let { ColorFilter.tint(it) })
    }
}

@Composable
fun Refresh(busy: Boolean, reload: () -> Unit) {
    var tapped by remember { mutableStateOf(false) }
    LaunchedEffect(tapped) {
        if (tapped) { delay(520); tapped = false }
    }
    FilledTonalIconButton(enabled = !busy,onClick = { tapped = true; reload() },
        colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Jelly(R.raw.j_retry, if (busy) "確認中" else "再読み込み", 23, spin = busy || tapped, tint = Color.White)
    }
}
