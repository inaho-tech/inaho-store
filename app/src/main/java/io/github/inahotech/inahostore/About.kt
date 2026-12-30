package io.github.inahotech.inahostore

import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.delay

private const val PROFILE = "https://github.com/inaho-tech"
private const val STORE_REPO = "$PROFILE/inaho-store"
private const val SOCIAL = "https://x.com/inaho_tech"

@Composable
fun StoreSplash(cold: Boolean) {
    var show by rememberSaveable { mutableStateOf(cold) }
    LaunchedEffect(Unit) { if (show) { delay(1500); show = false } }
    AnimatedVisibility(show,exit = fadeOut(tween(240))) {
        val progress = remember { Animatable(0f) }
        LaunchedEffect(Unit) { progress.animateTo(1f,tween(500,easing = LinearOutSlowInEasing)) }
        Box(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding().pointerInput(Unit) {
            awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() } }
        },contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally,verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Image(painterResource(R.drawable.store_bag),null,Modifier.size(96.dp).graphicsLayer {
                    scaleX = .88f + progress.value*.12f
                    scaleY = scaleX
                })
                Text("Inaho Store",color = Color.White,fontWeight = FontWeight.Bold,style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.graphicsLayer { translationY = (1f-progress.value)*12.dp.toPx() })
            }
            Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 32.dp),
                verticalAlignment = Alignment.CenterVertically,horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Image(painterResource(R.drawable.inaho_tech),null,Modifier.size(32.dp))
                Text("Inaho Tech",color = Color.White,style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
fun EmptyApps(home: Boolean,filter: Int,noCatalog: Boolean,offline: Boolean,reset: () -> Unit) {
    val allInstalled = home && filter == 2 && !noCatalog
    val title = when {
        noCatalog && offline -> "一覧を読み込めませんでした"
        noCatalog -> "公開中のアプリはありません"
        allInstalled -> "すべてインストール済みです"
        else -> "まだアプリがありません"
    }
    val description = when {
        noCatalog && offline -> "ネットワークに接続してから、もう一度お試しください。"
        noCatalog -> "新しいアプリが公開されるとここに表示されます。"
        allInstalled -> "新しいアプリが追加されると、ここに表示されます。"
        else -> "アプリをインストールすると、ここで更新を確認できます。"
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 36.dp,horizontal = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(90.dp).background(MaterialTheme.colorScheme.surfaceContainer,CircleShape),
            contentAlignment = Alignment.Center) {
            Jelly(if (allInstalled) R.raw.j_package else R.raw.j_inbox,size = 52,active = true)
            if (allInstalled) Box(Modifier.align(Alignment.BottomEnd).background(Color.Black,CircleShape).padding(3.dp)) {
                Jelly(R.raw.j_check,size = 28,active = true)
            }
        }
        Text(title,textAlign = TextAlign.Center,style = MaterialTheme.typography.titleLarge,fontWeight = FontWeight.Bold)
        Text(description,textAlign = TextAlign.Center,color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium)
        FilledTonalButton(onClick = reset,modifier = Modifier.heightIn(min = 48.dp)) {
            Text(if (noCatalog) "再読み込み" else "すべてのアプリを見る")
        }
    }
}

@Composable
private fun SettingLink(icon: Int,title: String,caption: String,action: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = action).padding(horizontal = 18.dp,vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Jelly(icon,size = 26)
        Column(Modifier.weight(1f),verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title,style = MaterialTheme.typography.titleSmall)
            Text(caption,style = MaterialTheme.typography.bodySmall,color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Jelly(R.raw.j_arrowright,size = 17,tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Group(title: String,content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth(),verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Spacer(Modifier.height(2.dp))
        Heading(title)
        Surface(color = MaterialTheme.colorScheme.surfaceContainer,shape = RoundedCornerShape(24.dp)) {
            Column(Modifier.fillMaxWidth(),content = content)
        }
    }
}

@Composable
fun InstallPermissions() {
    val ctx = LocalContext.current
    var install by remember { mutableStateOf(false) }
    var notify by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        install = ctx.packageManager.canRequestPackageInstalls()
        notify = ctx.getSystemService(NotificationManager::class.java).areNotificationsEnabled()
        onPauseOrDispose { }
    }
    Group("権限とバックグラウンド処理") {
        SettingLink(R.raw.j_package,"アプリのインストール",if (install) "許可済み" else "許可が必要です") {
            ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:${ctx.packageName}")))
        }
        HorizontalDivider(Modifier.padding(start = 58.dp))
        SettingLink(R.raw.j_bell,"進捗と確認の通知",if (notify) "通知設定を開く" else "通知はオフです") {
            ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,ctx.packageName))
        }
    }
}

@Composable
fun AboutStore(external: (String) -> Unit) {
    val ctx = LocalContext.current
    val version = remember { ctx.packageManager.getPackageInfo(ctx.packageName,0).versionName }
    var licenses by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Group("開発者") {
            Row(Modifier.padding(18.dp),verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Image(painterResource(R.drawable.inaho_tech),null,Modifier.size(62.dp).clip(CircleShape))
                Column {
                    Text("Inaho Tech",style = MaterialTheme.typography.titleLarge,fontWeight = FontWeight.Bold)
                    Text("@inaho-tech",color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            HorizontalDivider(Modifier.padding(horizontal = 18.dp))
            SettingLink(R.raw.j_user,"GitHub","github.com/inaho-tech") { external(PROFILE) }
            SettingLink(R.raw.j_externallink,"X","@inaho_tech") { external(SOCIAL) }
        }
        Group("このアプリについて") {
            Row(Modifier.padding(18.dp),verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Image(painterResource(R.drawable.store_bag),null,Modifier.size(48.dp))
                Column {
                    Heading("Inaho Store")
                    Text("バージョン $version",style = MaterialTheme.typography.bodySmall,color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            HorizontalDivider(Modifier.padding(horizontal = 18.dp))
            SettingLink(R.raw.j_code,"ソースコード","inaho-tech/inaho-store") { external(STORE_REPO) }
            SettingLink(R.raw.j_file,"オープンソースライセンス","使用ライブラリとライセンス全文") { licenses = true }
        }
        Text("設定とキャッシュは端末に保存します。アクセス解析や広告はありません。",
            Modifier.padding(horizontal = 12.dp),style = MaterialTheme.typography.bodySmall,color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (licenses) Licenses(external) { licenses = false }
}

private data class LicenseGroup(val title: String,val file: Int,val projects: List<Pair<String,String>>)
private val notices = listOf(
    LicenseGroup("MIT License",R.raw.madeofjelly_license,listOf(
        "Made of Jelly" to "https://github.com/minwookshin/madeofjelly"
    )),
    LicenseGroup("BSD 2-Clause License",R.raw.commonmark_license,listOf(
        "CommonMark Java" to "https://github.com/commonmark/commonmark-java"
    )),
    LicenseGroup("Apache License 2.0",R.raw.apache_license,listOf(
        "AndroidX ・ Compose ・ WorkManager" to "https://github.com/androidx/androidx",
        "Kotlin" to "https://github.com/JetBrains/kotlin",
        "Kotlin Coroutines" to "https://github.com/Kotlin/kotlinx.coroutines",
        "Kotlin Serialization" to "https://github.com/Kotlin/kotlinx.serialization",
        "Coil" to "https://github.com/coil-kt/coil",
        "OkHttp" to "https://github.com/square/okhttp",
        "Markwon" to "https://github.com/noties/Markwon"
    ))
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Licenses(external: (String) -> Unit,close: () -> Unit) {
    var reading by rememberSaveable { mutableIntStateOf(-1) }
    val selected = notices.getOrNull(reading)
    val back: () -> Unit = { if (reading >= 0) reading = -1 else close() }
    Dialog(onDismissRequest = back,properties = DialogProperties(usePlatformDefaultWidth = false,decorFitsSystemWindows = false)) {
        BackHandler { back() }
        Scaffold(topBar = {
            TopAppBar(title = { Text(selected?.title ?: "ライセンス") },navigationIcon = {
                IconButton(onClick = back) { Jelly(R.raw.j_arrowright,"戻る",angle = 180f,tint = Color.White) }
            })
        }) { padding ->
            Box(Modifier.fillMaxSize().padding(padding),contentAlignment = Alignment.TopCenter) {
                if (selected == null) {
                    LazyColumn(Modifier.widthIn(max = 700.dp).fillMaxSize(),contentPadding = PaddingValues(18.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        item { Text("Inaho Store で使用している主なライブラリです。名前をタップすると開発元のページが開きます。",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,style = MaterialTheme.typography.bodyMedium) }
                        itemsIndexed(notices) { index,group ->
                            Group(group.title) {
                                group.projects.forEach { (name,url) ->
                                    Row(Modifier.fillMaxWidth().clickable { external(url) }.padding(18.dp),
                                        verticalAlignment = Alignment.CenterVertically) {
                                        Text(name,Modifier.weight(1f),style = MaterialTheme.typography.titleSmall)
                                        Jelly(R.raw.j_externallink,size = 18)
                                    }
                                }
                                HorizontalDivider()
                                TextButton(onClick = { reading = index },modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp)) {
                                    Text("ライセンス全文を読む")
                                }
                            }
                        }
                    }
                } else {
                    val context = LocalContext.current
                    val text = remember(selected) {
                        context.resources.openRawResource(selected.file).bufferedReader().use { it.readText() }
                    }
                    SelectionContainer(Modifier.widthIn(max = 700.dp).verticalScroll(rememberScrollState()).padding(22.dp)) {
                        Text(text,style = MaterialTheme.typography.bodyMedium,lineHeight = 24.sp)
                    }
                }
            }
        }
    }
}
