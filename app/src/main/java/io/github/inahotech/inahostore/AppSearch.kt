package io.github.inahotech.inahostore

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import java.text.Normalizer
import java.util.Locale

private fun String.normalized() = Normalizer.normalize(this, Normalizer.Form.NFKC).lowercase(Locale.ROOT)

fun Entry.matchesSearch(query: String): Boolean {
    if (query.isBlank()) return true
    val text = "$name $shortSummary $summary ${features.joinToString(" ")} $applicationId $repository".normalized()
    return query.normalized().trim().split(Regex("\\s+")).all { it in text }
}

@Composable
fun AppSearch(query: String, change: (String) -> Unit) {
    val focus = LocalFocusManager.current
    var focused by remember { mutableStateOf(false) }
    val surface = MaterialTheme.colorScheme.surfaceContainer
    TextField(value = query,onValueChange = change,
        modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused },
        singleLine = true, shape = CircleShape,
        placeholder = { Text("アプリ名や説明で検索",maxLines = 1) },
        leadingIcon = { Jelly(R.raw.j_search,size = 25,active = focused) },
        trailingIcon = {
            if (query.isNotEmpty()) IconButton(onClick = { change("") }) {
                Jelly(R.raw.j_close,"検索をクリア",20,tint = MaterialTheme.colorScheme.onSurface)
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        colors = TextFieldDefaults.colors(focusedContainerColor = surface,unfocusedContainerColor = surface,
            focusedIndicatorColor = Color.Transparent,unfocusedIndicatorColor = Color.Transparent))
}

@Composable
fun CopyGitHubLink(app: Entry) {
    val context = LocalContext.current
    var copied by remember(app.repository) { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            kotlinx.coroutines.delay(1700)
            copied = false
        }
    }
    IconButton(onClick = {
        context.getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText(app.name,"https://github.com/${app.repository}"))
        copied = true
        if (Build.VERSION.SDK_INT < 33)
            Toast.makeText(context,"GitHub リンクをコピーしました",Toast.LENGTH_SHORT).show()
    }) {
        if (copied) Jelly(R.raw.j_check,"コピーしました",24)
        else Jelly(R.raw.j_copy,"共有用に GitHub リンクをコピー",24,tint = MaterialTheme.colorScheme.onSurface)
    }
}
