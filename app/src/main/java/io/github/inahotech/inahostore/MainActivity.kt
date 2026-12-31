package io.github.inahotech.inahostore

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.*
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.activity.SystemBarStyle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.*

class MainActivity : ComponentActivity() {
    private val model by viewModels<StoreModel>()
    private var enableOnReturn = false
    private val updates = MutableStateFlow(false)
    private val newApp = MutableStateFlow<String?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        updates.value = intent.action == "updates"
        if (intent.action == "newApp") newApp.value = intent.getStringExtra("appId")
        if (intent.action == "review") model.installs.review.value = true
    }

    override fun onResume() {
        super.onResume()
        model.installs.visible = true
        model.installs.reconcileSelfUpdate()
        model.installs.resumeBatch()
        model.scan()
        val allowed = getSystemService(android.app.NotificationManager::class.java).areNotificationsEnabled()
        if (enableOnReturn && allowed) model.notifyUpdates(true)
        enableOnReturn = false
        if (model.notifications.value && !allowed) model.notifyUpdates(false)
    }

    override fun onPause() {
        model.installs.visible = false
        super.onPause()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 31) splashScreen.setOnExitAnimationListener { it.remove() }
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        if (savedInstanceState == null) updates.value = intent.action == "updates"
        if (savedInstanceState == null && intent.action == "newApp") newApp.value = intent.getStringExtra("appId")
        setContent {
            MaterialTheme(colorScheme = InahoBlack) {
                Screen()
                StoreSplash(savedInstanceState == null && intent.action == Intent.ACTION_MAIN)
            }
        }
    }

    @Composable
    private fun Screen() {
        val state by model.snapshot.collectAsStateWithLifecycle()
        val activity = model.installs
        val transfer by activity.active.collectAsStateWithLifecycle()
        val snackbar = remember { SnackbarHostState() }
        var tab by rememberSaveable { mutableIntStateOf(0) }
        var selected by rememberSaveable { mutableStateOf<String?>(null) }
        var bulk by rememberSaveable { mutableStateOf(false) }
        var pending by rememberSaveable { mutableStateOf<String?>(null) }
        var tag by rememberSaveable { mutableStateOf<String?>(null) }
        var ask by rememberSaveable { mutableStateOf(false) }
        val row = state.rows.find { it.app.applicationId == selected }
        BackHandler(selected != null || tab != 0) { if (selected != null) selected = null else tab = 0 }
        fun show(text: String) { activity.message.value = text }
        fun launch(intent: Intent) {
            runCatching { startActivity(intent) }.onFailure { show("対応するアプリがありません") }
        }
        fun install() {
            if (bulk) {
                bulk = false
                activity.startBatch(model.order.value.arrange(model.snapshot.value.rows))
                return
            }
            val app = model.snapshot.value.rows.find { it.app.applicationId == pending }?.app
            val release = app?.releases?.find { it.tag == tag }
            if (app != null && release != null) activity.start(app, release)
            else show("対象のバージョンを再選択してください")
            pending = null
        }
        val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            if (packageManager.canRequestPackageInstalls()) install() else show("インストールは許可されていません")
        }
        val notify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            model.notifyUpdates(it)
            if (!it) show("通知が許可されていません")
        }
        LaunchedEffect(Unit) {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                activity.confirmation.filterNotNull().collect {
                    InstallNotice.dismiss(this@MainActivity)
                    activity.confirmation.value = null
                    launch(it)
                }
            }
        }
        LaunchedEffect(Unit) {
            newApp.filterNotNull().collect { selected = it; tab = 0; newApp.value = null }
        }
        LaunchedEffect(Unit) {
            updates.filter { it }.collect { selected = null; tab = 1; updates.value = false }
        }
        LaunchedEffect(Unit) {
            activity.message.filterNotNull().collectLatest {
                snackbar.showSnackbar(it)
                activity.message.compareAndSet(it,null)
            }
        }
        if (ask) AlertDialog(onDismissRequest = { ask = false },
            title = { Text("インストールを許可") },
            text = { Text("Android の設定で「この提供元のアプリを許可」をオンにして戻ると、選択した APK の取得を開始します。") },
            dismissButton = { TextButton(onClick = { ask = false }) { Text("キャンセル") } },
            confirmButton = { Button(onClick = {
                ask = false
                permission.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:$packageName")))
            }) { Text("設定を開く") } })
        val complete by model.welcomed.collectAsStateWithLifecycle()
        fun requestNotifications(enabled: Boolean) {
            if (enabled && Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
                (!model.askedNotifications || shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))) {
                model.askedNotifications = true
                notify.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else if (enabled && !getSystemService(android.app.NotificationManager::class.java).areNotificationsEnabled()) {
                enableOnReturn = true
                launch(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,packageName))
            } else model.notifyUpdates(enabled)
        }
        if (!complete) {
            Welcome(snackbar,
                allowInstalls = { launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:$packageName"))) },
                enableNotifications = { requestNotifications(true) },
                finish = model::finishWelcome)
            return
        }
        val review by activity.review.collectAsStateWithLifecycle()
        val queue by activity.batch.collectAsStateWithLifecycle()
        val ready = transfer?.takeIf { it.phase == Phase.READY }
        if (review && ready != null) {
            LaunchedEffect(ready) { InstallNotice.dismiss(this@MainActivity) }
            ReviewInstall(ready.target,state.rows.find { it.app.applicationId == ready.id }?.app,
                batch = queue?.takeIf { it.current == ready.target },
                approve = {
                    if (packageManager.canRequestPackageInstalls()) activity.approve()
                    else launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:$packageName")))
                },
                later = { activity.review.value = false },
                discard = activity::discard)
        }
        StoreUi(model, state, transfer, snackbar, tab, row,
            navigate = { tab = it; selected = null },
            select = { selected = it },
            updateAll = {
                bulk = true
                if (packageManager.canRequestPackageInstalls()) install() else ask = true
            },
            action = { item, release ->
                bulk = false
                val id = item.app.applicationId
                if (release == null) {
                    if (id == packageName) { selected = null; tab = 0 }
                    else packageManager.getLaunchIntentForPackage(id)?.let { launch(it) } ?: show("起動できません")
                } else {
                    pending = id
                    tag = release.tag
                    if (packageManager.canRequestPackageInstalls()) install() else ask = true
                }
            },
            notifications = ::requestNotifications,
            external = { launch(Intent(Intent.ACTION_VIEW,Uri.parse(it))) })
    }
}
