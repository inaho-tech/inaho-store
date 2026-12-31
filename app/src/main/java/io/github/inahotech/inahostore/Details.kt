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
import androidx.compose.ui.semantics.*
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

@Composable
private fun MarkdownText(content: String) {
    val ctx = LocalContext.current
    val renderer = remember(ctx) { Markwon.create(ctx) }
    val color = MaterialTheme.colorScheme.onSurface.toArgb()
    val link = MaterialTheme.colorScheme.tertiary.toArgb()
    AndroidView(factory = { TextView(it).apply { textSize = 15f; setLineSpacing(0f,1.18f) } },
        modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
        update = {
            it.setTextColor(color)
            it.setLinkTextColor(link)
            renderer.setMarkdown(it,content)
        })
}

@Composable
private fun DetailTitle(icon: Int, title: String) {
    Row(Modifier.padding(top = 8.dp).semantics { heading() },
        verticalAlignment = Alignment.CenterVertically,horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Jelly(icon,size = 22)
        Heading(title)
    }
}

@Composable
private fun FeatureSection(group: String, initiallyOpen: Boolean) {
    val lines = remember(group) { group.lines().filter { it.isNotBlank() } }
    if (lines.isEmpty()) return
    if (lines.size == 1) {
        Text("•  " + lines.first(),style = MaterialTheme.typography.bodyMedium)
        return
    }
    var expanded by rememberSaveable(group) { mutableStateOf(initiallyOpen) }
    val hint = if (expanded) "折りたたむ" else "展開"
    Column {
        Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
            .semantics { stateDescription = if (expanded) "展開中" else "折りたたみ中" }
            .clickable(role = Role.Button,onClickLabel = hint) { expanded = !expanded }
            .heightIn(min = 52.dp).padding(horizontal = 12.dp,vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(lines.first(),Modifier.weight(1f),style = MaterialTheme.typography.titleSmall,
                color = if (expanded) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface)
            Text("${lines.size - 1}項目",style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Jelly(R.raw.j_chevron,size = 20,active = expanded,angle = if (expanded) 180f else 0f)
        }
        AnimatedVisibility(expanded,enter = expandVertically(tween(220)) + fadeIn(),
            exit = shrinkVertically(tween(180)) + fadeOut()) {
            Column(Modifier.padding(start = 12.dp,end = 12.dp,bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                lines.drop(1).forEach { feature ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("•",color = MaterialTheme.colorScheme.tertiary)
                        Text(feature,style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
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
            val apk = row.latest?.choose(Build.SUPPORTED_ABIS)
            if (apk != null) {
                Surface(color = MaterialTheme.colorScheme.surfaceContainerLow,shape = RoundedCornerShape(18.dp)) {
                    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp,vertical = 14.dp)) {
                        val fieldWidth = 108.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f)
                        val columns = when {
                            maxWidth >= fieldWidth * 4 + 48.dp -> 4
                            maxWidth >= fieldWidth * 2 + 16.dp -> 2
                            else -> 1
                        }
                        val fields = listOf("最新版" to row.latest.versionName,
                            "更新日" to row.latest.publishedAt.take(10).replace('-', '/'),
                            "サイズ" to "%.1f MB".format(apk.sizeBytes / 1000000.0),
                            "対応 ABI" to apk.abi)
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            fields.chunked(columns).forEach { line ->
                                Row(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                    line.forEach { (label,value) ->
                                        Column(Modifier.weight(1f),verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                            Text(label,style = MaterialTheme.typography.labelSmall,color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Text(value,style = MaterialTheme.typography.titleSmall)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (app.screenshots.isNotEmpty()) item { Screenshots(app.screenshots) }
    item {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            DetailTitle(R.raw.j_file,"アプリの説明")
            app.summary.split("\n\n").filter { it.isNotBlank() }.forEach { paragraph ->
                Text(paragraph,style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
    if (app.features.isNotEmpty()) item {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            DetailTitle(R.raw.j_sparkles,"主な機能")
            Surface(shape = MaterialTheme.shapes.large,color = MaterialTheme.colorScheme.surfaceContainerLow) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                    app.features.forEachIndexed { index,group ->
                        if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 12.dp))
                        FeatureSection(group,initiallyOpen = index == 0)
                    }
                }
            }
        }
    }
    if (app.disclaimer.isNotBlank()) item {
        Surface(shape = RoundedCornerShape(18.dp),color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement = Arrangement.spacedBy(6.dp)) {
                DetailTitle(R.raw.j_circlealert,"免責事項・利用上の注意")
                MarkdownText(app.disclaimer)
                TextButton(onClick = {
                    val file = if (app.repository == "inaho-tech/veiload") "README.ja.md" else "README.md"
                    external("https://github.com/${app.repository}/blob/HEAD/$file")
                }) {
                    Text("GitHub で説明とライセンスを確認")
                    Spacer(Modifier.width(6.dp))
                    Jelly(R.raw.j_externallink,size = 18)
                }
            }
        }
    }
    item {
        Text("パッケージ名",style = MaterialTheme.typography.labelMedium,color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(app.applicationId,style = MaterialTheme.typography.bodyMedium)
    }
    if (app.allowPrerelease) item {
        SwitchRow(R.raw.j_sparkles,"ベータ版を受け取る",row.beta) { model.beta(app.applicationId,it) }
    }
    item { DetailTitle(R.raw.j_history,"バージョン履歴") }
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
                MarkdownText(release.notesMarkdown.ifBlank { "変更内容の記載はありません" })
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
        SwitchRow(R.raw.j_bell,"新着アプリと更新を通知",on,notifications)
        Text("起動時と約 6 時間ごとに、新着アプリと導入済みアプリの更新を確認します。",Modifier.padding(12.dp),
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
