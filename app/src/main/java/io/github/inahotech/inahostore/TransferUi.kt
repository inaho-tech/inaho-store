package io.github.inahotech.inahostore

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*
import coil.compose.AsyncImage
import kotlinx.coroutines.launch

private fun mb(bytes: Long) = "%.1f MB".format(bytes / 1_000_000.0)

@Composable
fun TransferInfo(transfer: Transfer) {
    val accent = MaterialTheme.colorScheme.tertiary
    val percent = transfer.progress?.let { "  ${(it*100).toInt()}%" }.orEmpty()
    Text(transfer.label + percent,color = accent,style = MaterialTheme.typography.labelMedium)
    Text(when (transfer.phase) {
        Phase.DOWNLOADING -> "${mb(transfer.bytes)} / ${mb(transfer.target.apk.sizeBytes)}"
        Phase.READY -> "取得済み  ·  v${transfer.target.version}"
        else -> "v${transfer.target.version}"
    },style = MaterialTheme.typography.bodySmall,color = MaterialTheme.colorScheme.onSurfaceVariant)
}

// Touch adaptation of Made of Jelly ContextMeter (Minwook Shin, MIT).
@Composable
fun InstallMeter(app: Entry,transfer: Transfer?,side: Int) {
    if (transfer == null || transfer.id != app.applicationId) {
        Logo(app,side)
        return
    }
    val target = transfer.target
    val accent = MaterialTheme.colorScheme.tertiary
    val percent = transfer.progress
    var expanded by remember(target,transfer.phase) { mutableStateOf(false) }
    val fraction by animateFloatAsState(percent ?: 1f,tween(550),label = "bytes")
    val bar by animateFloatAsState(percent ?: 1f,tween(450),label = "meter")
    Box(Modifier.size(side.dp).clickable(onClickLabel = "進捗の詳細") { expanded = !expanded },
        contentAlignment = Alignment.Center) {
        if (percent != null || transfer.phase == Phase.READY) {
            CircularProgressIndicator(progress = { fraction },modifier = Modifier.fillMaxSize(),
                color = accent,trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,strokeWidth = 3.dp,
                strokeCap = StrokeCap.Round)
        } else CircularProgressIndicator(Modifier.fillMaxSize(),color = accent,strokeWidth = 3.dp)
        Logo(app,(side*.65f).toInt())
        DropdownMenu(expanded = expanded,onDismissRequest = { expanded = false },
            shape = RoundedCornerShape(21.dp),containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
            val pop = remember { Animatable(.89f) }
            LaunchedEffect(Unit) {
                pop.animateTo(1f,tween(320,easing = CubicBezierEasing(.2f,1.35f,.33f,1f)))
            }
            Column(Modifier.width(248.dp).graphicsLayer {
                scaleX = pop.value; scaleY = pop.value; transformOrigin = TransformOrigin(.5f,0f)
            }.padding(horizontal = 16.dp,vertical = 10.dp),verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically,horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Jelly(if (percent == null) R.raw.j_package else R.raw.j_download,size = 20,active = true)
                    Heading(app.name + "  " + target.version)
                }
                if (percent != null || transfer.phase == Phase.READY)
                    LinearProgressIndicator(progress = { bar },modifier = Modifier.fillMaxWidth().height(8.dp),color = accent)
                else LinearProgressIndicator(Modifier.fillMaxWidth(),color = accent)
                TransferInfo(transfer)
                if (percent != null) Text("残り " + mb(target.apk.sizeBytes-transfer.bytes),
                    style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

@Composable
fun TransferAction(transfer: Transfer,modifier: Modifier,iconOnly: Boolean) {
    val installer = (LocalContext.current.applicationContext as Store).installs
    if (iconOnly && transfer.phase in listOf(Phase.DOWNLOADING,Phase.READY)) {
        val cancel = transfer.phase == Phase.DOWNLOADING
        OutlinedIconButton(onClick = {
            if (cancel) installer.cancel() else installer.review.value = true
        },modifier = modifier.size(48.dp)) {
            Jelly(if (cancel) R.raw.j_stop else R.raw.j_check,
                if (cancel) "キャンセル" else "確認する",22,tint = LocalContentColor.current)
        }
        return
    }
    when (transfer.phase) {
        Phase.DOWNLOADING -> OutlinedButton(onClick = installer::cancel,modifier = modifier.heightIn(min = 48.dp),
            contentPadding = PaddingValues(horizontal = 10.dp)) {
            Jelly(R.raw.j_stop,size = 16,tint = LocalContentColor.current)
            Spacer(Modifier.width(4.dp))
            Text("キャンセル",fontSize = 13.sp,maxLines = 1)
        }
        Phase.READY -> Button(onClick = { installer.review.value = true },modifier = modifier.heightIn(min = 48.dp),
            contentPadding = PaddingValues(horizontal = 15.dp)) {
            Text("確認する",fontSize = 13.sp,maxLines = 1)
        }
        else -> Box(modifier.heightIn(min = 48.dp),contentAlignment = Alignment.Center) {
            Jelly(if (transfer.phase == Phase.SYSTEM) R.raw.j_clock else R.raw.j_loader,
                transfer.label,24,spin = transfer.phase != Phase.SYSTEM)
        }
    }
}

@Composable
fun BatchControls(queue: UpdateBatch?,count: Int,total: Int,enabled: Boolean,start: () -> Unit,stop: () -> Unit) {
    if (queue == null) {
        Button(onClick = start,enabled = enabled,modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Jelly(R.raw.j_download,size = 20,tint = LocalContentColor.current)
            Spacer(Modifier.width(8.dp))
            Text(if (count == total) "すべて更新（${count}件）" else "対応アプリを更新（${count}件）")
        }
    } else {
        Row(Modifier.fillMaxWidth(),verticalAlignment = Alignment.CenterVertically) {
            Text("一括更新  ${queue.index+1} / ${queue.targets.size}",Modifier.weight(1f),
                style = MaterialTheme.typography.titleSmall)
            if (queue.remaining.isNotEmpty()) TextButton(onClick = stop) { Text("残りを中止") }
        }
    }
}

@Composable
fun ReviewInstall(target: InstallTarget,entry: Entry?,batch: UpdateBatch?,approve: () -> Unit,later: () -> Unit,discard: () -> Unit) {
    var deleting by rememberSaveable(target.id) { mutableStateOf(false) }
    val action = if (target.update) "更新" else "インストール"
    // Back and outside taps defer the decision. Only the explicit delete action discards the APK.
    Dialog(onDismissRequest = { if (deleting) deleting = false else later() }) {
        Surface(shape = RoundedCornerShape(30.dp),color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (entry != null) Logo(entry,70) else Jelly(R.raw.j_package,size = 64)
                Text(target.name,style = MaterialTheme.typography.headlineSmall,fontWeight = FontWeight.Bold)
                Text("v${target.version}  ·  ${mb(target.apk.sizeBytes)}  ·  ${target.apk.abi}",
                    style = MaterialTheme.typography.bodySmall,color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp),verticalAlignment = Alignment.CenterVertically) {
                    Jelly(if (deleting) R.raw.j_trash else R.raw.j_check,size = 22,active = true)
                    Text(if (deleting) "取得した APK を削除しますか？" else "ダウンロード・検証完了",
                        style = MaterialTheme.typography.titleSmall)
                }
                if (batch != null && !deleting && batch.remaining.isNotEmpty()) {
                    Text("続けて更新するアプリ",fontWeight = FontWeight.Bold)
                    batch.remaining.forEach { next ->
                        Text("${next.name}  ·  v${next.version}",style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Text(when {
                    deleting -> "もう一度取得するには再ダウンロードが必要です。"
                    batch != null && batch.remaining.isNotEmpty() ->
                        "上記のアプリを順に取得・検証して更新します。Android の確認が必要な場合があります。"
                    else -> "今すぐ${action}しますか？\nAndroid の確認画面が開く場合があります。"
                },textAlign = TextAlign.Center,style = MaterialTheme.typography.bodyMedium)
                Button(onClick = if (deleting) discard else approve,modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp)) {
                    Text(when {
                        deleting -> "APK を削除"
                        batch != null && batch.remaining.isNotEmpty() -> "${batch.remaining.size+1}件をまとめて更新"
                        else -> "${action}する"
                    })
                }
                if (deleting) TextButton(onClick = { deleting = false }) { Text("戻る") }
                else Row(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { deleting = true }) { Text("削除",color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    TextButton(onClick = later) { Text("あとで") }
                }
            }
        }
    }
}

@Composable
fun Screenshots(urls: List<String>) {
    val strip = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var selected by rememberSaveable(urls) { mutableIntStateOf(-1) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(),verticalAlignment = Alignment.CenterVertically,horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Jelly(R.raw.j_gallery,size = 23,active = true)
            Box(Modifier.weight(1f)) { Heading("スクリーンショット") }
            Text("${urls.size} 枚",color = MaterialTheme.colorScheme.onSurfaceVariant,style = MaterialTheme.typography.labelLarge)
        }
        LazyRow(state = strip,horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            itemsIndexed(urls) { i,url ->
                AsyncImage(url,"スクリーンショット ${i+1} / ${urls.size}",Modifier.height(264.dp).width(124.dp)
                    .clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
                    .clickable { selected = i },contentScale = ContentScale.Fit)
            }
        }
    }
    if (selected in urls.indices) {
        val pager = rememberPagerState(initialPage = selected) { urls.size }
        fun close() {
            val last = pager.currentPage
            selected = -1
            scope.launch { strip.scrollToItem(last) }
        }
        Dialog(onDismissRequest = ::close,properties = DialogProperties(usePlatformDefaultWidth = false,decorFitsSystemWindows = false)) {
            Column(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp),verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.size(48.dp))
                    Text("${pager.currentPage+1} / ${urls.size}",Modifier.weight(1f),textAlign = TextAlign.Center,color = Color.White)
                    IconButton(onClick = ::close) { Jelly(R.raw.j_close,"閉じる",tint = Color.White) }
                }
                HorizontalPager(state = pager,modifier = Modifier.weight(1f).fillMaxWidth(),pageSpacing = 12.dp,
                    beyondViewportPageCount = 1) { i ->
                    AsyncImage(urls[i],"スクリーンショット ${i+1}",Modifier.fillMaxSize(),contentScale = ContentScale.Fit)
                }
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp),horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically) {
                    IconButton(enabled = pager.currentPage > 0,onClick = {
                        scope.launch { pager.animateScrollToPage(pager.currentPage-1) }
                    }) { Jelly(R.raw.j_arrowright,"前の画像",angle = 180f,tint = LocalContentColor.current) }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (urls.size <= 12) repeat(urls.size) { index ->
                            val active = index == pager.currentPage
                            val width by animateDpAsState(if (active) 20.dp else 6.dp,label = "page dot")
                            Box(Modifier.width(width).height(6.dp).background(if (active) Color.White else Color.DarkGray,CircleShape))
                        }
                    }
                    IconButton(enabled = pager.currentPage < urls.lastIndex,onClick = {
                        scope.launch { pager.animateScrollToPage(pager.currentPage+1) }
                    }) { Jelly(R.raw.j_arrowright,"次の画像",tint = LocalContentColor.current) }
                }
            }
        }
    }
}
