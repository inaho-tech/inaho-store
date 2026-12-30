package io.github.inahotech.inahostore

import android.os.Build
import android.widget.TextView
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import io.noties.markwon.Markwon
import java.text.DateFormat
import java.util.Date

@Composable
fun SwitchRow(icon: Int, label: String, on: Boolean, set: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { set(!on) },
        verticalAlignment = Alignment.CenterVertically,horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Jelly(icon,active = on)
        Text(label,Modifier.weight(1f))
        Switch(checked = on,onCheckedChange = null,
            thumbContent = if (on) { { Jelly(R.raw.j_check,size = 18,active = true) } } else null)
    }
}

fun LazyListScope.details(row: Listing, model: StoreModel, transfer: Transfer?,
    action: (Listing,Release?) -> Unit, external: (String) -> Unit) {
    val app = row.app
    item {
        Row(verticalAlignment = Alignment.CenterVertically,horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            Logo(app,84)
            Column {
                Text("inaho-tech", color = MaterialTheme.colorScheme.primary)
                Text(version(row),style = MaterialTheme.typography.titleMedium)
                Text(app.applicationId, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    item { Text(app.summary) }
    item {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PrimaryAction(row,transfer,action)
            OutlinedButton(onClick = { external("https://github.com/" + app.repository) }) {
                Jelly(R.raw.j_externallink,size = 20)
                Text("  GitHub")
            }
        }
    }
    if (app.screenshots.isNotEmpty()) item {
        var open by remember { mutableStateOf<String?>(null) }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            itemsIndexed(app.screenshots) { i,url ->
                AsyncImage(url,"スクリーンショット ${i + 1}",Modifier.height(264.dp).width(128.dp)
                    .clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
                    .clickable { open = url },contentScale = ContentScale.Fit)
            }
        }
        open?.let { url ->
            Dialog(onDismissRequest = { open = null }) {
                AsyncImage(url,"閉じる",Modifier.fillMaxSize().clickable { open = null })
            }
        }
    }
    if (app.allowPrerelease) item {
        SwitchRow(R.raw.j_sparkles,"ベータ版を受け取る",row.beta) { model.beta(app.applicationId,it) }
    }
    item { HorizontalDivider() }
    item { Heading("バージョン履歴") }
    val releases = app.releases.filter { row.beta || !it.prerelease }
    if (releases.isEmpty()) item { Text("公開されたバージョンはありません") }
    items(releases,key = { it.tag }) { release ->
        var expanded by rememberSaveable { mutableStateOf(row.latest == release) }
        var confirm by remember { mutableStateOf(false) }
        val apk = release.choose(Build.SUPPORTED_ABIS)
        val older = row.installed != null && compareVersions(row.installed,release.versionName) > 0
        Column(Modifier.fillMaxWidth().animateContentSize()) {
            Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Heading(release.tag + if (release.prerelease) "  ベータ" else "")
                    Text(release.publishedAt.take(10) + "  ·  " + (apk?.let {
                        "%.1f MB  ·  %s".format(it.sizeBytes / 1000000.0,it.abi)
                    } ?: "非対応"),style = MaterialTheme.typography.bodySmall)
                }
                Jelly(R.raw.j_chevron,if (expanded) "折りたたむ" else "展開",22,expanded,if (expanded) 180f else 0f)
            }
            if (expanded) {
                val ctx = LocalContext.current
                val renderer = remember(ctx) { Markwon.create(ctx) }
                val color = MaterialTheme.colorScheme.onSurface.toArgb()
                val link = MaterialTheme.colorScheme.primary.toArgb()
                AndroidView(factory = { TextView(it).apply { textSize = 15f; setLineSpacing(0f,1.18f) } },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                    update = {
                        it.setTextColor(color)
                        it.setLinkTextColor(link)
                        renderer.setMarkdown(it,release.notesMarkdown.ifBlank { "変更内容の記載はありません" })
                    })
                TextButton(enabled = apk != null && transfer == null,onClick = { confirm = true }) {
                    Jelly(if (older) R.raw.j_restore else R.raw.j_download,size = 22)
                    Text("  このバージョンをインストール")
                }
            }
        }
        if (confirm) AlertDialog(onDismissRequest = { confirm = false },
            title = { Text(app.name + " " + release.tag) },
            text = { Text(if (older) "Android は通常、旧版への上書きを許可しません。削除するとデータが失われる場合があります。自動で削除することはありません。"
                else "このバージョンをダウンロードしてインストールしますか？") },
            confirmButton = { Button(onClick = { confirm = false; action(row,release) }) { Text("続ける") } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("キャンセル") } })
    }
}

fun LazyListScope.settings(model: StoreModel, state: Snapshot, notifications: (Boolean) -> Unit, external: (String) -> Unit) {
    item { Heading("アップデート") }
    item {
        val on by model.notifications.collectAsStateWithLifecycle()
        SwitchRow(R.raw.j_bell,"更新を通知する",on,notifications)
        Text("ネットワーク接続時に約 6 時間ごとに確認します。",style = MaterialTheme.typography.bodySmall)
    }
    if (Build.VERSION.SDK_INT >= 31) item {
        val dynamic by model.dynamic.collectAsStateWithLifecycle()
        SwitchRow(R.raw.j_sparkles,"壁紙の色を使う",dynamic,model::colors)
    }
    item { HorizontalDivider() }
    item { Heading("カタログ") }
    item {
        Text(if (state.time > 0) "最終取得  " + DateFormat.getDateTimeInstance().format(Date(state.time))
            else "アプリに同梱された一覧を使用中")
        TextButton(onClick = model::refresh) { Jelly(R.raw.j_cloudsync); Text("  今すぐ再読み込み") }
    }
    item { PrivateAccess(model) }
    item { HorizontalDivider() }
    item {
        Heading("Inaho Store")
        Text("設定とキャッシュは端末に保存します。アクセス解析や広告はありません。")
        TextButton(onClick = { external("https://github.com/inaho-tech/inaho-store") }) {
            Jelly(R.raw.j_externallink); Text("  GitHub")
        }
        var license by remember { mutableStateOf(false) }
        TextButton(onClick = { license = true }) { Text("Made of Jelly  ·  MIT License") }
        if (license) {
            val context = LocalContext.current
            val text = remember { context.resources.openRawResource(R.raw.madeofjelly_license).bufferedReader().use { it.readText() } }
            AlertDialog(onDismissRequest = { license = false },title = { Text("Made of Jelly") },
                text = { Text(text,Modifier.verticalScroll(rememberScrollState())) },
                confirmButton = { TextButton(onClick = { license = false }) { Text("閉じる") } })
        }
    }
}
