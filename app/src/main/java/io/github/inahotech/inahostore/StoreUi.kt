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
fun Jelly(icon: Int, description: String? = null, size: Int = 26, active: Boolean = false, angle: Float = 0f) {
    val scale = remember { Animatable(1f) }
    LaunchedEffect(active) {
        if (active) {
            if (icon == R.raw.j_download) {
                // JellyDownload's impact and rebound, applied to the SVG as one layer.
                scale.animateTo(1f, keyframes {
                    durationMillis = 720
                    1f at 187
                    .803f at 284
                    1.065f at 410
                    1f at 518
                })
            } else {
                scale.animateTo(.79f,tween(85))
                scale.animateTo(1f,spring(.29f,480f))
            }
        }
    }
    AsyncImage(icon, description, Modifier.size(size.dp).graphicsLayer {
        scaleX = 1f + (1f - scale.value) * (if (icon == R.raw.j_download) .355f else 1f)
        scaleY = scale.value
        rotationZ = angle + (scale.value - 1) * 40
        if (icon == R.raw.j_download) transformOrigin = TransformOrigin(.5f,.9f)
    })
}

@Composable
fun Logo(app: Entry, side: Int) {
    Box(Modifier.size(side.dp).clip(RoundedCornerShape((side/4).dp))
        .background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
        if (app.iconUrl == null) AsyncImage(R.drawable.inaho,null,Modifier.fillMaxSize())
        else coil.compose.SubcomposeAsyncImage(app.iconUrl,null,Modifier.fillMaxSize(),
            error = { Box(contentAlignment = Alignment.Center) { Text(app.name.take(1),style=MaterialTheme.typography.headlineSmall) } })
    }
}

@Composable
private fun DestinationIcon(i: Int, active: Boolean, count: Int) {
    BadgedBox(badge = { if (i == 1 && count > 0) Badge { Text("$count") } }) {
        Jelly(listOf(R.raw.j_home,R.raw.j_download,R.raw.j_settings)[i], active = active)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoreUi(model: StoreModel, state: Snapshot, transfer: Transfer?, snackbar: SnackbarHostState,
    tab: Int, detail: Listing?, navigate: (Int) -> Unit, select: (String?) -> Unit,
    action: (Listing,Release?) -> Unit, notifications: (Boolean) -> Unit, external: (String) -> Unit) {
    val busy by model.busy.collectAsStateWithLifecycle()
    val labels = listOf("ホーム","アップデート","設定")
    val updates = state.rows.filter { it.update }
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 700.dp
        Row {
            if (wide) NavigationRail {
                labels.forEachIndexed { i,label ->
                    NavigationRailItem(selected = tab == i, onClick = { navigate(i) },
                        icon = { DestinationIcon(i,tab == i,updates.size) }, label = { Text(label) })
                }
            }
            Scaffold(snackbarHost = { SnackbarHost(snackbar) },
                topBar = {
                    TopAppBar(title = { Text(detail?.app?.name ?: if (tab == 0) "Inaho Store" else labels[tab],
                        fontWeight = FontWeight.Bold) },
                        navigationIcon = {
                            if (detail != null) IconButton(onClick = { select(null) }) {
                                Jelly(R.raw.j_arrowright,"戻る",angle = 180f)
                            }
                        },
                        actions = {
                            if (tab != 2) IconButton(enabled = !busy,onClick = model::refresh) {
                                Jelly(R.raw.j_cloudsync,"再読み込み",30,busy)
                            }
                        })
                },
                bottomBar = {
                    if (!wide && detail == null) NavigationBar {
                        labels.forEachIndexed { i,label ->
                            NavigationBarItem(selected = tab == i,onClick = { navigate(i) },
                                icon = { DestinationIcon(i,tab == i,updates.size) }, label = { Text(label) })
                        }
                    }
                }) { padding ->
                Column(Modifier.padding(padding).fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (transfer != null) {
                        val name = state.rows.find { it.app.applicationId == transfer.id }?.app?.name.orEmpty()
                        Surface(color = colors.secondaryContainer) {
                            Column(Modifier.widthIn(max = 740.dp).fillMaxWidth().padding(horizontal = 20.dp,vertical = 8.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Jelly(R.raw.j_download, size = 22, active = true)
                                    Text("  $name  ·  ${transfer.label}",Modifier.weight(1f))
                                    transfer.progress?.let {
                                        Text("${(it * 100).toInt()}%")
                                        IconButton(onClick = model.installs::cancel) { Jelly(R.raw.j_close,"キャンセル") }
                                    }
                                }
                                if (transfer.progress == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                                else LinearProgressIndicator(progress = { transfer.progress },modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                    key(tab,detail?.app?.applicationId) {
                        LazyColumn(Modifier.widthIn(max = 740.dp).fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = 20.dp,vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            if (state.offline && tab != 2) item {
                                Text(if (state.time == 0L) "最新情報を取得できないため、同梱の一覧を表示しています"
                                    else "通信できないため、保存済みの一覧を表示しています",
                                    color = colors.onSurfaceVariant,style = MaterialTheme.typography.bodySmall)
                            }
                            when {
                                detail != null -> details(detail,model,transfer,action,external)
                                tab == 2 -> settings(model,state,notifications,external)
                                else -> {
                                    item {
                                        Surface(shape = RoundedCornerShape(26.dp),color = colors.secondaryContainer,
                                            onClick = { if (tab == 0) navigate(1) else model.refresh() }) {
                                            Row(Modifier.fillMaxWidth().padding(20.dp),verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                                Jelly(if (updates.isEmpty()) R.raw.j_check else R.raw.j_package,size = 48,active = true)
                                                Column(Modifier.weight(1f)) {
                                                    Text(when {
                                                        state.rows.isEmpty() -> "読み込み中"
                                                        updates.isNotEmpty() -> "${updates.size} 件の更新があります"
                                                        state.rows.none { it.installed != null } -> "アプリを見つける"
                                                        else -> "利用できる更新はありません"
                                                    },style = MaterialTheme.typography.titleMedium)
                                                    Text(if (state.time == 0L) "同梱カタログ" else
                                                        "最終確認  " + DateFormat.getDateTimeInstance(3,3).format(Date(state.time)),
                                                        style = MaterialTheme.typography.bodySmall)
                                                }
                                                Jelly(if (tab == 0) R.raw.j_arrowright else R.raw.j_cloudsync)
                                            }
                                        }
                                    }
                                    if (tab == 0) item { Heading("すべてのアプリ") }
                                    items(if (tab == 0) state.rows else updates,key = { it.app.applicationId }) { item ->
                                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                                            .clickable { select(item.app.applicationId) }.padding(vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                            Logo(item.app,54)
                                            Column(Modifier.weight(1f)) {
                                                Text(item.app.name,style = MaterialTheme.typography.titleMedium)
                                                Text(version(item),color = colors.onSurfaceVariant,style = MaterialTheme.typography.bodySmall)
                                            }
                                            PrimaryAction(item,transfer,action)
                                        }
                                    }
                                    if (tab == 1 && updates.isEmpty()) item {
                                        TextButton(onClick = { navigate(0) }) { Text("すべてのアプリを見る") }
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

fun version(row: Listing) = when {
    row.update -> "${row.installed} → ${row.latest?.versionName}"
    row.installed != null -> row.installed + "  ·  導入済み"
    else -> row.latest?.versionName ?: "未公開"
}

@Composable
fun Heading(title: String) {
    Text(title,style = MaterialTheme.typography.titleMedium,fontWeight = FontWeight.Bold)
}

@Composable
fun PrimaryAction(row: Listing, transfer: Transfer?, action: (Listing, Release?) -> Unit) {
    if (row.installed != null && !row.update) {
        FilledTonalButton(onClick = { action(row,null) }) { Text("開く") }
    } else Button(enabled = transfer == null && row.latest != null,onClick = { action(row,row.latest) },
        contentPadding = PaddingValues(horizontal = 16.dp)) { Text(row.action) }
}
