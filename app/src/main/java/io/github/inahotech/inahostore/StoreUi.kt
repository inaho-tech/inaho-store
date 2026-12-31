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
import androidx.compose.ui.platform.LocalLayoutDirection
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

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import kotlinx.coroutines.delay

@Composable
fun Logo(app: Entry, side: Int) {
    Box(Modifier.requiredSize(side.dp).clip(RoundedCornerShape((side/4).dp))
        .background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
        if (app.iconUrl == null) AsyncImage(R.drawable.store_bag,null,Modifier.fillMaxSize())
        else coil.compose.SubcomposeAsyncImage(app.iconUrl,null,Modifier.fillMaxSize(),contentScale = ContentScale.Fit,
            error = { Box(contentAlignment = Alignment.Center) { Text(app.name.take(1),style=MaterialTheme.typography.headlineSmall) } })
    }
}

@Composable
fun DestinationIcon(i: Int, active: Boolean, count: Int) {
    BadgedBox(badge = { if (i == 1 && count > 0) Badge { Text("$count") } }) {
        Jelly(listOf(R.raw.j_home,R.raw.j_download,R.raw.j_settings)[i], active = active)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoreUi(model: StoreModel, state: Snapshot, transfer: Transfer?, snackbar: SnackbarHostState,
    tab: Int, detail: Listing?, navigate: (Int) -> Unit, select: (String?) -> Unit,
    updateAll: () -> Unit, action: (Listing,Release?) -> Unit, notifications: (Boolean) -> Unit, external: (String) -> Unit) {
    val busy by model.busy.collectAsStateWithLifecycle()

    val labels = listOf("ホーム","更新","設定")
    val order by model.order.collectAsStateWithLifecycle()
    val sorted = remember(state.rows,order) { order.arrange(state.rows) }
    val sections = remember(sorted,transfer?.id) { updateSections(sorted,transfer?.id) }
    val updates = sections.updates
    val queue by model.installs.batch.collectAsStateWithLifecycle()
    val storeId = LocalContext.current.packageName
    val eligible = remember(sorted,storeId) { updateTargets(sorted,Build.SUPPORTED_ABIS,storeId) }
    val colors = MaterialTheme.colorScheme
    val saved = rememberSaveableStateHolder()
    val page = detail?.app?.applicationId ?: tab.toString()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 700.dp
        val floating = !wide && detail == null
        val backdrop = rememberDockBackdrop(floating)
        val direction = LocalLayoutDirection.current
        Row {
            if (wide) NavigationRail(containerColor = colors.surfaceContainerLow) {
                labels.forEachIndexed { i,label ->
                    NavigationRailItem(selected = tab == i,onClick = { navigate(i) },
                        icon = { DestinationIcon(i,tab == i,updates.size) },label = { Text(label) })
                }
            }
            Scaffold(snackbarHost = { SnackbarHost(snackbar) },
                topBar = {
                    TopAppBar(title = {
                        AnimatedContent(detail?.app?.name ?: if (tab == 0) "Inaho Store" else labels[tab],
                            label = "title") {
                            Text(it,fontWeight = FontWeight.Bold,letterSpacing = (-.7).sp,
                                fontSize = if (detail == null) 27.sp else 21.sp,maxLines = 1,overflow = TextOverflow.Ellipsis)
                        }
                    }, navigationIcon = {
                        if (detail != null) IconButton(onClick = { select(null) }) {
                            Jelly(R.raw.j_arrowright,"戻る",angle = 180f,tint = colors.onSurface)
                        }
                    },actions = {
                        if (detail != null) CopyGitHubLink(detail.app)
                        if (detail != null) IconButton(onClick = { external("https://github.com/" + detail.app.repository) }) {
                            Jelly(R.raw.j_externallink,"GitHub を開く",24,tint = colors.onSurface)
                        } else if (tab != 2) {
                            SortMenu(order,model::changeOrder)
                            Refresh(busy,model::refresh)
                        }
                        Spacer(Modifier.width(10.dp))
                    })
                },
                bottomBar = {
                    if (floating) MagneticDock(labels,tab,updates.size,navigate,backdrop)
                }) { padding ->
                // Scaffold still measures the dock for snackbars. Only the final scroll
                // position needs to clear it; the viewport extends to the bottom edge.
                val bottomSpace = if (floating) padding.calculateBottomPadding() else 0.dp
                val viewport = if (floating) PaddingValues(
                    start = padding.calculateStartPadding(direction),
                    top = padding.calculateTopPadding(),
                    end = padding.calculateEndPadding(direction)
                ) else padding
                Column(Modifier.fillMaxSize().dockSource(backdrop).padding(viewport),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    AnimatedContent(page, modifier = Modifier.weight(1f).widthIn(max = 760.dp).fillMaxWidth(),
                        transitionSpec = {
                            val forward = if (targetState.length > 1 || (initialState.length == 1 && targetState > initialState)) 1 else -1
                            (slideInHorizontally(tween(320)) { it * forward / 5 } + fadeIn(tween(220,50))) togetherWith
                                (slideOutHorizontally(tween(220)) { -it * forward / 8 } + fadeOut(tween(145)))
                        },label = "page") { key ->
                        saved.SaveableStateProvider(key) {
                            val item = state.rows.find { it.app.applicationId == key }
                            val list = rememberLazyListState()
                            var previous by rememberSaveable { mutableStateOf(order.name) }
                            LaunchedEffect(order) {
                                if (previous != order.name) {
                                    previous = order.name
                                    list.scrollToItem(0)
                                }
                            }
                            var filter by rememberSaveable { mutableIntStateOf(0) }
                            var query by rememberSaveable { mutableStateOf("") }
                            val matches = remember(sorted,query) { sorted.filter { it.app.matchesSearch(query) } }
                            val rows = matches.filter {
                                when (filter) { 1 -> it.installed != null || it.app.applicationId == transfer?.id; 2 -> it.installed == null; else -> true }
                            }
                            LazyColumn(Modifier.fillMaxSize(),state = list,
                                contentPadding = PaddingValues(start = 18.dp,end = 18.dp,top = 10.dp,bottom = if (floating) bottomSpace + 8.dp else 32.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                if (state.offline && key != "2") item {
                                    Text(if (state.time == 0L) "接続できません。アプリに同梱された一覧を表示中です。"
                                        else "接続できません。前回の一覧を表示中です。",
                                        color = colors.onSurfaceVariant,style = MaterialTheme.typography.bodySmall)
                                }
                                when {
                                    item != null -> details(item,model,transfer,action,external)
                                    key == "2" -> settings(model,state,notifications,external)
                                    else -> {
                                        val home = key == "0"
                                        item("summary") {
                                            Overview(state,busy,updates.size,home) { if (home) navigate(1) else model.refresh() }
                                        }
                                        if (home) item("search") {
                                            AppSearch(query) { query = it }
                                        }
                                        if (home) item("filters") {
                                            LiquidTabs(filter) { filter = it }
                                        }
                                        fun LazyListScope.appRows(entries: List<Listing>) {
                                            itemsIndexed(entries,key = { _,r -> r.app.applicationId }) { index,r ->
                                                Box(Modifier.animateItem()) {
                                                    AppRow(r,transfer,action,{ select(r.app.applicationId) },index,
                                                        queue?.remaining?.any { it.id == r.app.applicationId } == true)
                                                }
                                            }
                                        }
                                        if (!home) {
                                            appRows(sections.inProgress)
                                            if (updates.isNotEmpty()) item("updates-heading") { Heading("更新できるアプリ") }
                                        }
                                        if (!home && (queue != null || eligible.isNotEmpty())) item("batch") {
                                            BatchControls(queue,eligible.size,updates.size,transfer == null && !busy,
                                                updateAll,model.installs::stopBatch)
                                        }
                                        val empty = if (home) rows.isEmpty() else
                                            sections.inProgress.isEmpty() && updates.isEmpty() && sections.installed.isEmpty()
                                        if (empty && home && query.isNotBlank()) item {
                                            Column(Modifier.fillMaxWidth().padding(vertical = 24.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally) {
                                                Jelly(R.raw.j_search,size = 40)
                                                Text("一致するアプリがありません",fontWeight = FontWeight.Bold)
                                                TextButton(onClick = { query = ""; filter = 0 }) { Text("検索と絞り込みを解除") }
                                            }
                                        } else if (empty && !busy) item {
                                            EmptyApps(home,filter,state.rows.isEmpty(),state.offline) {
                                                if (state.rows.isEmpty()) model.refresh()
                                                else if (!home) navigate(0)
                                                else filter = 0
                                            }
                                        }
                                        if (home) {
                                            appRows(rows.sortedByDescending { it.app.applicationId == transfer?.id })
                                        } else {
                                            appRows(updates)
                                            if (sections.installed.isNotEmpty()) {
                                                item("installed-heading") { Heading("インストール済み") }
                                                appRows(sections.installed)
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
    }
}

@Composable
private fun Overview(state: Snapshot,busy: Boolean,count: Int,home: Boolean,click: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val installed = state.rows.count { it.installed != null }
    val title = when {
        busy -> "更新を確認中"
        count > 0 -> "$count 件の更新があります"
        state.offline -> "オフライン"
        else -> "すべて最新です"
    }
    Surface(onClick = click,enabled = home || !busy,shape = RoundedCornerShape(28.dp),color = colors.surfaceContainer) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp,vertical = 22.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(56.dp),contentAlignment = Alignment.Center) {
                val ratio by animateFloatAsState(if (installed == 0) 0f else (installed-count).toFloat()/installed,
                    tween(550),label = "installed")
                if (busy) CircularProgressIndicator(Modifier.fillMaxSize(),strokeWidth = 3.dp)
                else CircularProgressIndicator(progress = { ratio },modifier = Modifier.fillMaxSize(),strokeWidth = 3.dp,
                    color = if (count == 0 && !state.offline) colors.tertiary else colors.primary, trackColor = colors.outlineVariant)
                AnimatedContent(when { busy -> R.raw.j_cloudsync; state.offline -> R.raw.j_package; count > 0 -> R.raw.j_download; else -> R.raw.j_check },
                    label = "status") { Jelly(it,size = 30,active = true) }
            }
            Column(Modifier.weight(1f),verticalArrangement = Arrangement.spacedBy(5.dp)) {
                AnimatedContent(title,label = "summary") { Text(it,style = MaterialTheme.typography.titleMedium,fontWeight = FontWeight.Bold) }
                if (!home) Text(if (state.time == 0L) "同梱カタログ"
                    else "最終確認  " + DateFormat.getDateTimeInstance(3,3).format(Date(state.time)),
                    color = colors.onSurfaceVariant,style = MaterialTheme.typography.bodySmall)
            }
            Jelly(if (home) R.raw.j_arrowright else R.raw.j_retry,if (home) "更新一覧" else "再確認",20,spin = busy && !home,tint = colors.onSurface)
        }
    }
}

@Composable
private fun AppRow(row: Listing,transfer: Transfer?,action: (Listing,Release?) -> Unit,open: () -> Unit,index: Int,queued: Boolean) {
    val colors = MaterialTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) .975f else 1f,spring(.63f,540f),label = "row press")
    val entrance = remember { Animatable(0f) }
    LaunchedEffect(Unit) { entrance.animateTo(1f,tween(260,index.coerceAtMost(5)*32)) }
    BoxWithConstraints(Modifier.fillMaxWidth().graphicsLayer {
        alpha = entrance.value
        translationY = (1f-entrance.value)*16.dp.toPx()
        scaleX = scale; scaleY = scale
    }.clip(RoundedCornerShape(18.dp)).clickable(interactionSource = source,indication = ripple(),onClick = open)
        .padding(vertical = 6.dp)) {
        val density = LocalDensity.current
        val tight = maxWidth < 340.dp || density.fontScale > 1.2f
        val side = if (tight) 48 else 56
        val gap = if (tight) 8.dp else 14.dp
        val current = transfer?.takeIf { it.id == row.app.applicationId }
        val label = when (current?.phase) {
            Phase.DOWNLOADING -> "キャンセル"
            Phase.READY -> "確認する"
            else -> row.action
        }
        val textWidth = rememberTextMeasurer().measure(label,style = MaterialTheme.typography.labelLarge.copy(
            fontSize = 13.sp,fontWeight = FontWeight.SemiBold),maxLines = 1).size.width
        val extra = when (label) {
            "更新" -> 53.dp
            "キャンセル" -> 40.dp
            else -> 30.dp
        }
        val budget = (maxWidth - side.dp - gap * 2 - 112.dp).coerceAtLeast(48.dp)
        val iconOnly = maxOf(84.dp,with(density) { textWidth.toDp() } + extra + 2.dp) > budget
        Row(Modifier.fillMaxWidth(),verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(gap)) {
            InstallMeter(row.app,transfer,side)
            Column(Modifier.weight(1f),verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(row.app.name,style = MaterialTheme.typography.titleMedium,fontWeight = FontWeight.Bold,
                    maxLines = 2,overflow = TextOverflow.Ellipsis)
                Text(row.app.shortSummary.ifBlank { row.app.summary.lineSequence().first() },
                    style = MaterialTheme.typography.bodySmall,color = colors.onSurfaceVariant,
                    maxLines = 1,overflow = TextOverflow.Ellipsis)
                if (current != null) TransferInfo(current)
                else {
                    val date = row.latest?.publishedAt?.take(10)?.replace('-', '/')
                    val metadata = if (!tight && date != null && !row.update && row.installed == null)
                        "${version(row)}  ·  $date" else version(row)
                    Text(metadata,color = if (row.update) colors.tertiary else colors.onSurfaceVariant,
                        style = MaterialTheme.typography.labelSmall)
                }
            }
            if (queued) {
                Row(Modifier.widthIn(max = budget),verticalAlignment = Alignment.CenterVertically) {
                    Jelly(R.raw.j_clock,"更新待ち",20)
                    if (!iconOnly) Text(" 更新待ち",style = MaterialTheme.typography.labelMedium)
                }
            } else PrimaryAction(row,transfer,action,Modifier.widthIn(max = budget),iconOnly)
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
fun PrimaryAction(row: Listing, transfer: Transfer?, action: (Listing, Release?) -> Unit, modifier: Modifier = Modifier, iconOnly: Boolean = false) {
    val opening = row.installed != null && !row.update
    if (transfer != null && transfer.id == row.app.applicationId) {
        TransferAction(transfer,modifier,iconOnly)
        return
    }
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) .91f else 1f,spring(.52f,650f),label = "press")
    val colors = MaterialTheme.colorScheme
    if (iconOnly) {
        val icon = when {
            opening -> R.raw.j_arrowright
            row.update -> R.raw.j_retry
            row.latest == null -> R.raw.j_clock
            else -> R.raw.j_download
        }
        FilledIconButton(onClick = { action(row,if (opening) null else row.latest) },
            modifier = modifier.size(48.dp).scale(scale),interactionSource = source,
            enabled = opening || (row.latest != null && transfer == null),
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = if (opening) colors.surfaceContainerHigh else colors.primary,
                contentColor = if (opening) colors.onSurface else colors.onPrimary)) {
            Jelly(icon,row.action,23,tint = LocalContentColor.current)
        }
        return
    }
    val background by animateColorAsState(if (opening) colors.surfaceContainerHigh else colors.primary,label = "button")
    val foreground = if (opening) colors.onSurface else colors.onPrimary
    Button(onClick = { action(row,if (opening) null else row.latest) },interactionSource = source,
        modifier = modifier.scale(scale).heightIn(min = 48.dp).widthIn(min = 84.dp).animateContentSize(),
        enabled = opening || (row.latest != null && transfer == null),
        colors = ButtonDefaults.buttonColors(containerColor = background,contentColor = foreground,
            disabledContainerColor = colors.surfaceContainer,disabledContentColor = colors.onSurfaceVariant),
        contentPadding = PaddingValues(horizontal = 15.dp,vertical = 9.dp)) {
        AnimatedContent(row.action,label = "action") { label ->
            Row(verticalAlignment = Alignment.CenterVertically,horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (label == "更新") Jelly(R.raw.j_download,size = 17,active = true,tint = foreground)
                Text(label,maxLines = 1,
                    fontSize = 13.sp,fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
