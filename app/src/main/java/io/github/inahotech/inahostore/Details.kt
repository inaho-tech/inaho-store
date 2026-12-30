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

import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.window.DialogProperties

@Composable
fun SwitchRow(icon: Int, label: String, on: Boolean, set: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 68.dp).clip(RoundedCornerShape(20.dp))
        .background(MaterialTheme.colorScheme.surfaceContainer)
        .toggleable(value = on,role = Role.Switch,onValueChange = set).padding(horizontal = 16.dp,vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Jelly(icon,active = on)
        Text(label,Modifier.weight(1f))
        // The official artwork starts on the right (on).
        Jelly(R.raw.j_toggle,size = 52,active = !on)
    }
}

fun LazyListScope.details(row: Listing, model: StoreModel, transfer: Transfer?,
    action: (Listing,Release?) -> Unit, external: (String) -> Unit) {
    val app = row.app
    item {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically,horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                val appear = remember { Animatable(.84f) }
                LaunchedEffect(Unit) { appear.animateTo(1f,spring(.57f,360f)) }
                Box(Modifier.scale(appear.value)) { InstallMeter(app,transfer,88) }
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(app.name,style = MaterialTheme.typography.headlineSmall,fontWeight = FontWeight.Bold)
                    Text("Inaho Tech",color = MaterialTheme.colorScheme.tertiary)
                    if (transfer?.id == app.applicationId) TransferInfo(transfer)
                    else Text(version(row),style = MaterialTheme.typography.bodySmall,color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            PrimaryAction(row,transfer,action,Modifier.fillMaxWidth())
            Text(app.summary,style = MaterialTheme.typography.bodyLarge)
            val apk = row.latest?.choose(Build.SUPPORTED_ABIS)
            if (apk != null) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerLow,shape = RoundedCornerShape(18.dp)) {
                    FlowRow(Modifier.fillMaxWidth().padding(16.dp),horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf("最新版" to row.latest.versionName, "サイズ" to "%.1f MB".format(apk.sizeBytes / 1000000.0),
                            "対応 ABI" to apk.abi).forEach { (label,value) ->
                            Column(Modifier.padding(end = 6.dp)) {
                                Text(label,style = MaterialTheme.typography.labelSmall,color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(value,style = MaterialTheme.typography.titleSmall)
                            }
                        }
                    }
                }
            }
        }
    }
    if (app.screenshots.isNotEmpty()) item { Screenshots(app.screenshots) }
    if (app.allowPrerelease) item {
        SwitchRow(R.raw.j_sparkles,"ベータ版を受け取る",row.beta) { model.beta(app.applicationId,it) }
    }
    item { Text(app.applicationId,style = MaterialTheme.typography.bodySmall,color = MaterialTheme.colorScheme.onSurfaceVariant) }
    item { Row(verticalAlignment = Alignment.CenterVertically,horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Jelly(R.raw.j_history,size = 22,active = true)
        Heading("バージョン履歴")
    } }
    val releases = app.releases.filter { row.beta || !it.prerelease }
    if (releases.isEmpty()) item { Text("公開されたバージョンはありません") }
    items(releases,key = { it.tag }) { release ->
        var expanded by rememberSaveable { mutableStateOf(row.latest == release) }
        var confirm by remember { mutableStateOf(false) }
        val apk = release.choose(Build.SUPPORTED_ABIS)
        val older = row.installed != null && compareVersions(row.installed,release.versionName) > 0
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow).padding(14.dp)) {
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
            AnimatedVisibility(visible = expanded,enter = expandVertically(tween(280)) + fadeIn(),exit = shrinkVertically(tween(210)) + fadeOut()) {
                Column {
                val ctx = LocalContext.current
                val renderer = remember(ctx) { Markwon.create(ctx) }
                val color = MaterialTheme.colorScheme.onSurface.toArgb()
                val link = MaterialTheme.colorScheme.tertiary.toArgb()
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
        }
        if (confirm) AlertDialog(onDismissRequest = { confirm = false },
            title = { Text(app.name + " " + release.tag) },
            text = { Text(if (older) "Android は通常、旧版への上書きを許可しません。削除するとデータが失われる場合があります。自動で削除することはありません。"
                else "ダウンロード完了後にインストールを確認できます。取得を開始しますか？") },
            confirmButton = { Button(onClick = { confirm = false; action(row,release) }) { Text("続ける") } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("キャンセル") } })
    }
}


fun LazyListScope.settings(model: StoreModel, state: Snapshot, notifications: (Boolean) -> Unit, external: (String) -> Unit) {
    item { Heading("アップデート") }
    item {
        val on by model.notifications.collectAsStateWithLifecycle()
        SwitchRow(R.raw.j_bell,"更新を通知する",on,notifications)
        Text("起動時と約 6 時間ごとに確認し、更新があれば通知します。",Modifier.padding(12.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,style = MaterialTheme.typography.bodySmall)
    }
    item {
        val busy by model.busy.collectAsStateWithLifecycle()
        Surface(shape = RoundedCornerShape(22.dp),color = MaterialTheme.colorScheme.surfaceContainer) {
            Row(Modifier.padding(16.dp),verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f),verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Heading("カタログ")
                    Text(when {
                        busy -> "確認中…"
                        state.offline -> "オフライン・保存済みの一覧を表示中"
                        state.time > 0 -> "最終取得  " + DateFormat.getDateTimeInstance(3,3).format(Date(state.time))
                        else -> "同梱された一覧を使用中"
                    },color = MaterialTheme.colorScheme.onSurfaceVariant,style = MaterialTheme.typography.bodySmall)
                }
                Refresh(busy,model::refresh)
            }
        }
    }
    item { InstallPermissions() }
    item { AboutStore(external) }
}
