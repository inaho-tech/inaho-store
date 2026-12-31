package io.github.inahotech.inahostore

import android.app.NotificationManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.LifecycleResumeEffect
import coil.compose.AsyncImage

@Composable
private fun WelcomeArt(permissions: Boolean) {
    val colors = MaterialTheme.colorScheme
    val entry = remember { Animatable(0f) }
    LaunchedEffect(Unit) { entry.animateTo(1f,spring(.62f,230f)) }
    Box(Modifier.fillMaxWidth().height(if (permissions) 106.dp else 158.dp),contentAlignment = Alignment.Center) {
        val side = if (permissions) 98 else 148
        Box(Modifier.size(side.dp).border(1.dp,colors.surfaceContainerHigh,CircleShape))
        Box(Modifier.size((side*.78f).dp).background(colors.surfaceContainerLow,CircleShape))
        AsyncImage(R.drawable.store_bag,null,Modifier.size((side*.55f).dp).graphicsLayer {
            scaleX = .7f + .3f*entry.value
            scaleY = scaleX
            rotationZ = -14f*(1f-entry.value)
        })
        listOf(if (permissions) R.raw.j_bell else R.raw.j_cloudsync,
            if (permissions) R.raw.j_download else R.raw.j_package).forEachIndexed { i,icon ->
            val sign = if (i == 0) -1 else 1
            Box(Modifier.graphicsLayer {
                translationX = sign*side*.51f*entry.value* density
                translationY = sign*side*.17f*entry.value*density
                alpha = entry.value.coerceIn(0f,1f)
            }.size(if (permissions) 40.dp else 52.dp).background(colors.surfaceContainer,CircleShape),
                contentAlignment = Alignment.Center) {
                Jelly(icon,size = if (permissions) 24 else 32,active = true)
            }
        }
    }
}

@Composable
private fun Feature(icon: Int, title: String, explanation: String) {
    Row(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(48.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh,RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center) { Jelly(icon,size = 28,active = true) }
        Column(Modifier.weight(1f),verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title,style = MaterialTheme.typography.titleMedium,fontWeight = FontWeight.SemiBold)
            Text(explanation,style = MaterialTheme.typography.bodyMedium,color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PermissionCard(icon: Int,title: String,description: String,allowed: Boolean,label: String,request: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow,shape = RoundedCornerShape(24.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Feature(icon,title,description)
            if (allowed) {
                Text("設定済み",color = MaterialTheme.colorScheme.tertiary,modifier = Modifier.align(Alignment.End)
                    .padding(10.dp).semantics { liveRegion = LiveRegionMode.Polite })
            } else {
                FilledTonalButton(onClick = request,modifier = Modifier.align(Alignment.End).heightIn(min = 48.dp)) {
                    Text(label)
                }
            }
        }
    }
}

@Composable
fun Welcome(snackbar: SnackbarHostState, allowInstalls: () -> Unit,
    enableNotifications: () -> Unit, finish: () -> Unit) {
    val ctx = LocalContext.current
    var permissions by rememberSaveable { mutableStateOf(false) }
    var canInstall by remember { mutableStateOf(ctx.packageManager.canRequestPackageInstalls()) }
    var canNotify by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        canInstall = ctx.packageManager.canRequestPackageInstalls()
        canNotify = ctx.getSystemService(NotificationManager::class.java).areNotificationsEnabled()
        onPauseOrDispose { }
    }
    var warn by rememberSaveable { mutableStateOf(false) }
    if (warn) AlertDialog(
        onDismissRequest = { warn = false },
        icon = { Jelly(R.raw.j_circlealert,size = 44,active = true) },
        title = { Text("許可せずに進みますか？") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!canInstall) Text("インストールの許可がないと、アプリの追加や更新はできません。")
                if (!canNotify) Text("通知の許可がないと、進捗や確認が必要なときのお知らせが届きません。ストアに戻って確認してください。")
                Text("あとから設定で変更できます。",color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { Button(onClick = { warn = false }) { Text("設定に戻る") } },
        dismissButton = { TextButton(onClick = { warn = false; finish() }) { Text("このまま進む") } }
    )
    BackHandler(permissions && !warn) { permissions = false }
    Scaffold(snackbarHost = { SnackbarHost(snackbar) }, bottomBar = {
        Box(Modifier.fillMaxWidth().navigationBarsPadding(),contentAlignment = Alignment.Center) {
            Button(onClick = { when { !permissions -> permissions = true; !canInstall || !canNotify -> warn = true; else -> finish() } },
                modifier = Modifier.widthIn(max = 540.dp).fillMaxWidth()
                    .padding(horizontal = 24.dp,vertical = 16.dp).heightIn(min = 56.dp)) {
                Text(if (permissions) "ストアを開く" else "次へ",style = MaterialTheme.typography.titleMedium)
            }
        }
    }) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 540.dp).fillMaxSize().padding(horizontal = 24.dp)) {
                Row(Modifier.fillMaxWidth().height(54.dp),verticalAlignment = Alignment.CenterVertically) {
                    if (permissions) IconButton(onClick = { permissions = false }) {
                        Jelly(R.raw.j_arrowright,"戻る",angle = 180f,tint = Color.White)
                    } else Spacer(Modifier.width(48.dp))
                    Spacer(Modifier.weight(1f))
                    repeat(2) { i ->
                        val active = permissions == (i == 1)
                        val length by animateDpAsState(if (active) 28.dp else 8.dp,label = "step")
                        Box(Modifier.padding(3.dp).height(7.dp).width(length)
                            .background(if (active) Color.White else MaterialTheme.colorScheme.outlineVariant,CircleShape))
                    }
                    Spacer(Modifier.weight(1f))
                    Spacer(Modifier.width(48.dp))
                }
                AnimatedContent(permissions,modifier = Modifier.weight(1f).fillMaxWidth(),
                    transitionSpec = {
                        val direction = if (targetState) 1 else -1
                        (fadeIn(tween(230,80)) + slideInHorizontally(tween(340)) { it*direction/4 }) togetherWith
                            (fadeOut(tween(150)) + slideOutHorizontally(tween(200)) { -it*direction/5 })
                    },label = "welcome page") { setup ->
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(18.dp,Alignment.CenterVertically)) {
                        WelcomeArt(setup)
                        Text(if (setup) "利用の準備" else "Inaho Store へようこそ",
                            style = MaterialTheme.typography.headlineSmall,fontWeight = FontWeight.Bold,
                            modifier = Modifier.semantics { heading() })
                        if (!setup) {
                            Text("Inaho Tech のアプリを、ここからまとめて管理できます。",
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Feature(R.raw.j_download,"アプリを見つける","対応する APK を自動で選び、ダウンロード後に整合性を確認します。")
                            Feature(R.raw.j_restore,"変更点を見比べる","詳細画面で過去のリリースを確認し、アプリごとにベータ版も選べます。")
                            Feature(R.raw.j_bell,"更新を見逃さない","通知をオンにすると、ストア自身を含むアプリの更新をお知らせします。")
                        } else {
                            Text("ほかのアプリを開いても、取得とインストール準備は続きます。Android の確認が必要なときは通知から戻れます。",color = MaterialTheme.colorScheme.onSurfaceVariant)
                            PermissionCard(R.raw.j_package,"アプリのインストール",
                                "Android の設定で、この提供元からのインストールを許可してください。",
                                canInstall,"設定を開く",allowInstalls)
                            PermissionCard(R.raw.j_bell,"インストールと更新の通知",
                                "新着アプリや更新、インストールの進捗をお知らせします。新着と更新の通知は設定で切り替えられます。",
                                canNotify,"通知をオンにする",enableNotifications)
                        }
                    }
                }
            }
        }
    }
}
