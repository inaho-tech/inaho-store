package io.github.inahotech.inahostore

import android.app.PendingIntent
import android.content.*
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.Call
import okhttp3.Request
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

@Serializable
data class InstallTarget(val id: String, val name: String, val version: String, val apk: Apk, val update: Boolean)

enum class Phase { DOWNLOADING, VERIFYING, READY, INSTALLING, SYSTEM }

data class Transfer(val target: InstallTarget, val phase: Phase, val bytes: Long = 0L) {
    val id get() = target.id
    val progress get() = if (phase == Phase.DOWNLOADING) bytes.toFloat()/target.apk.sizeBytes else null
    val label get() = when (phase) {
        Phase.DOWNLOADING -> if (target.update) "更新をダウンロード中" else "ダウンロード中"
        Phase.VERIFYING -> "検証中"
        Phase.READY -> "インストール待ち"
        Phase.INSTALLING -> if (target.update) "更新中" else "インストール中"
        Phase.SYSTEM -> "Android の確認待ち"
    }
}

internal fun InstallTarget.completedSelfUpdate(storeId: String, installed: String?): Boolean =
    id == storeId && !installed.isNullOrBlank() && compareVersions(installed,version) >= 0

class Installer(private val store: Store) {
    private val prefs get() = store.repo.prefs
    private val pm get() = store.packageManager
    private val file get() = File(store.noBackupFilesDir,"pending.apk")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    @Volatile private var call: Call? = null
    var visible = false
    val active = MutableStateFlow<Transfer?>(null)
    val message = MutableStateFlow<String?>(null)
    val confirmation = MutableStateFlow<Intent?>(null)
    val review = MutableStateFlow(false)

    val batch = MutableStateFlow(prefs.getString("batch",null)?.let {
        runCatching { Json.decodeFromString<UpdateBatch>(it) }.getOrNull()
    }?.takeIf { it.index in it.targets.indices })

    private fun saveBatch(value: UpdateBatch?) {
        batch.value = value
        prefs.edit().putString("batch",value?.let { Json.encodeToString(it) }).apply()
    }

    fun stopBatch() = saveBatch(null)

    fun startBatch(rows: List<Listing>) {
        if (active.value != null || batch.value != null) return
        val targets = updateTargets(rows,Build.SUPPORTED_ABIS,store.packageName)
        if (targets.isEmpty()) {
            message.value = "この端末で更新できるアプリがありません"
            return
        }
        saveBatch(UpdateBatch(targets))
        resumeBatch()
    }

    private fun stillRequired(target: InstallTarget): Boolean {
        val installed = try {
            pm.getPackageInfo(target.id,0).versionName ?: "0"
        } catch (_: PackageManager.NameNotFoundException) { return false }
        return compareVersions(target.version,installed) > 0
    }

    fun resumeBatch() {
        if (active.value != null) return
        while (true) {
            val queue = batch.value ?: return
            if (stillRequired(queue.current)) {
                begin(queue.current,false)
                return
            }
            saveBatch(queue.next())
        }
    }

    init {
        val saved = prefs.getString("verified",null)
        val target = saved?.let { runCatching { Json.decodeFromString<InstallTarget>(it) }.getOrNull() }
        // Package replacement can kill our process before InstallResult runs.
        // Reconcile the old verified record before restoring any session or prompt.
        if (target != null && batch.value?.current == target && !stillRequired(target)) {
            clear()
            saveBatch(batch.value?.next())
        } else if (target != null && completed(target)) {
            clear()
        } else if (target != null && file.isFile) {
            val session = prefs.getInt("session",-1)
            if (session >= 0 && pm.packageInstaller.getSessionInfo(session) != null) {
                active.value = Transfer(target,Phase.SYSTEM)
            } else {
                prefs.edit().remove("session").remove("sessionName").apply()
                ready(target)
            }
        } else if (saved != null) {
            clear()
        }
    }

    private fun completed(target: InstallTarget): Boolean {
        if (target.id != store.packageName) return false
        return target.completedSelfUpdate(store.packageName,pm.getPackageInfo(store.packageName,0).versionName)
    }

    fun reconcileSelfUpdate() {
        val transfer = active.value ?: return
        if (transfer.phase in listOf(Phase.READY,Phase.SYSTEM,Phase.INSTALLING) && completed(transfer.target)) clear()
    }

    fun cancel() {
        if (active.value?.phase == Phase.DOWNLOADING) {
            stopBatch()
            job?.cancel()
            call?.cancel()
        }
    }

    private fun clear() {
        prefs.edit().remove("verified").remove("session").remove("sessionName").apply()
        file.delete()
        confirmation.value = null
        review.value = false
        active.value = null
        InstallNotice.dismiss(store)
    }

    fun discard() {
        if (active.value?.phase == Phase.READY) {
            stopBatch()
            clear()
        }
    }

    private fun ready(target: InstallTarget) {
        if (completed(target)) return clear()
        active.value = Transfer(target,Phase.READY)
        review.value = true
        if (!visible) InstallNotice.ready(store,target.name)
    }

    fun start(entry: Entry, release: Release) {
        if (active.value != null || batch.value != null) return
        val apk = release.choose(Build.SUPPORTED_ABIS)
        if (apk == null) {
            message.value = "この端末に対応する APK がありません"
            return
        }
        val id = entry.applicationId
        val installed = runCatching { pm.getPackageInfo(id,0) }.isSuccess
        begin(InstallTarget(id,entry.name,release.versionName,apk,installed),false)
    }

    fun approve() {
        val ready = active.value?.takeIf { it.phase == Phase.READY } ?: return
        review.value = false
        batch.value?.takeIf { it.current == ready.target }?.let { saveBatch(it.copy(approved = true)) }
        begin(ready.target,true)
    }

    private fun begin(target: InstallTarget,approved: Boolean) {
        active.value = Transfer(target,if (approved) Phase.VERIFYING else Phase.DOWNLOADING)
        try {
            store.startForegroundService(Intent(store,InstallService::class.java)
                .putExtra("target",Json.encodeToString(target)).putExtra("approved",approved))
        } catch (_: RuntimeException) {
            if (approved) {
                stopBatch()
                ready(target)
            } else {
                active.value = null
                if (visible) stopBatch()
                else if (batch.value != null) InstallNotice.result(store,target.name,"ストアを開いて一括更新を再開してください")
            }
            message.value = "画面を開いたまま再試行してください"
        }
    }

    fun perform(target: InstallTarget,approved: Boolean,finished: () -> Unit) {
        if (job?.isActive == true) return
        job = scope.launch {
            var verified = false
            try {
                withContext(Dispatchers.IO) {
                    if (!approved) download(target,file)
                    ensureActive()
                    active.value = Transfer(target,Phase.VERIFYING)
                    if (approved) {
                        // Recheck the exact file after a deferred confirmation or process restart.
                        check(file.length() == target.apk.sizeBytes) { "APK サイズ不一致" }
                        val digest = MessageDigest.getInstance("SHA-256")
                        file.inputStream().buffered().use { input ->
                            val buf = ByteArray(65536)
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                digest.update(buf,0,n)
                            }
                        }
                        check(digest.digest().toHexString() == target.apk.sha256) { "APK の整合性を確認できません" }
                    }
                    verify(target.id,file)
                    ensureActive()
                    val queued = batch.value?.takeIf { it.current == target }
                    if (queued != null) check(stillRequired(target)) { "更新対象が変更されました" }
                    if (approved || queued?.authorizes(target) == true) {
                        // Keep the exact target recoverable if Android interrupts a batch.
                        if (!approved) check(prefs.edit().putString("verified",Json.encodeToString(target)).commit())
                        verified = true
                        active.value = Transfer(target,Phase.INSTALLING)
                        commit(target.id,target.name,file)
                    } else {
                        check(prefs.edit().putString("verified",Json.encodeToString(target)).commit())
                    }
                }
                if (!verified) ready(target)
            } catch (e: Exception) {
                val text = if (!isActive) "キャンセルしました" else e.message ?: "インストールに失敗しました"
                stopBatch()
                if (verified) ready(target) else clear()
                message.value = text
                if (!visible && isActive && !verified) InstallNotice.result(store,target.name,text)
            } finally {
                call = null
                finished()
            }
        }
    }

    private suspend fun download(target: InstallTarget, file: File) {
        val apk = target.apk
        val digest = MessageDigest.getInstance("SHA-256")
        val source = Request.Builder().url(apk.url).build()
        val request = store.repo.client.newCall(source)
        call = request
        currentCoroutineContext().ensureActive()
        request.execute().use { response ->
            check(response.isSuccessful && response.request.url.isHttps) { "取得失敗 HTTP ${response.code}" }
            val input = response.body.byteStream()
            file.outputStream().use { out ->
                val buffer = ByteArray(65536)
                var total = 0L
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val count = input.read(buffer)
                    if (count < 0) break
                    total += count
                    check(total <= apk.sizeBytes) { "APK サイズ不一致" }
                    out.write(buffer, 0, count)
                    digest.update(buffer, 0, count)
                    active.value = Transfer(target,Phase.DOWNLOADING,total)
                }
                check(total == apk.sizeBytes && digest.digest().toHexString() == apk.sha256) {
                    "APK の整合性を確認できません。取得を中止しました"
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun verify(id: String, file: File) {
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val archive = pm.getPackageArchiveInfo(file.path, flags)
        check(archive != null && archive.packageName == id) { "APK のパッケージ名が一致しません" }
        val old = try { pm.getPackageInfo(id, flags) } catch (_: PackageManager.NameNotFoundException) { null }
        if (Build.VERSION.SDK_INT >= 28) {
            val signing = checkNotNull(archive.signingInfo) { "署名がありません" }
            val allowed = signing.signingCertificateHistory ?: signing.apkContentsSigners
            if (old != null) {
                check(old.signingInfo?.apkContentsSigners?.all { it in allowed } == true) { "既存アプリと署名が異なります" }
                check(archive.longVersionCode >= old.longVersionCode) { "旧版への変更には手動での削除が必要です。データ消失にご注意ください" }
            }
        } else {
            check(!archive.signatures.isNullOrEmpty()) { "署名がありません" }
            if (old != null) {
                check(old.signatures.contentEquals(archive.signatures)) { "署名が異なります" }
                check(archive.versionCode >= old.versionCode) { "Android が旧版への更新を制限しています" }
            }
        }
    }

    private fun commit(id: String, name: String, file: File) {
        val installer = pm.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(id)
            setSize(file.length())
            if (Build.VERSION.SDK_INT >= 31 && (id == store.packageName ||
                runCatching { pm.getInstallSourceInfo(id).installingPackageName }.getOrNull() == store.packageName)) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }
        val sessionId = installer.createSession(params)
        try {
            installer.openSession(sessionId).use { session ->
                session.openWrite("base.apk", 0, file.length()).use { out ->
                    file.inputStream().use { it.copyTo(out) }
                    session.fsync(out)
                }
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                val callback = PendingIntent.getBroadcast(store, sessionId,
                    Intent(store, InstallResult::class.java).setAction("inaho.install.$sessionId"), flags)
                check(prefs.edit().putInt("session", sessionId).putString("sessionName",name).commit())
                session.commit(callback.intentSender)
            }
        } catch (e: Exception) {
            prefs.edit().remove("session").remove("sessionName").apply()
            installer.abandonSession(sessionId)
            throw e
        }
    }

    @Suppress("DEPRECATION")
    fun result(intent: Intent) {
        val session = prefs.getInt("session", -1)
        if (session < 0 || intent.action != "inaho.install.$session") return
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            val prompt = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
            if (prompt != null) {
                active.value = active.value?.copy(phase = Phase.SYSTEM)
                confirmation.value = prompt
                if (!visible) InstallNotice.confirm(store,session,prompt,prefs.getString("sessionName",null) ?: "Inaho Store")
                return
            }
        }
        val name = prefs.getString("sessionName",null) ?: "Inaho Store"
        prefs.edit().remove("session").remove("sessionName").apply()
        InstallNotice.dismiss(store)
        confirmation.value = null
        val target = active.value?.target
        val queue = batch.value
        if (queue != null) {
            saveBatch(if (status == PackageInstaller.STATUS_SUCCESS && queue.current == target) queue.next() else null)
        }
        if (status == PackageInstaller.STATUS_FAILURE_ABORTED && target != null && file.isFile) {
            ready(target)
            return
        }
        clear()
        if (batch.value != null) resumeBatch()
        message.value = when (status) {
            PackageInstaller.STATUS_SUCCESS -> if (queue == null) "インストールしました" else if (queue.remaining.isEmpty())
                "一括更新が完了しました" else "$name を更新しました"
            PackageInstaller.STATUS_FAILURE_ABORTED -> "インストールを中止しました"
            PackageInstaller.STATUS_FAILURE_STORAGE -> "空き容量が不足しています"
            else -> "インストール失敗（$status）" + intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
        }
        if (!visible && batch.value == null) InstallNotice.result(store,name,message.value.orEmpty())
        scope.launch {
            store.repo.scan()
            UpdateNotice.sync(store,automatic = false)
        }
    }
}

class StoreReplaced : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val store = context.applicationContext as Store
        store.installs.reconcileSelfUpdate()
        UpdateNotice.scheduleIfEnabled(store)
        if (!store.repo.prefs.getBoolean("notify",false)) return
        // The update summary may still list the store until the next network check.
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                store.repo.scan()
                UpdateNotice.sync(store,automatic = false)
            } finally {
                pending.finish()
            }
        }
    }
}

class InstallResult : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        (context.applicationContext as Store).installs.result(intent)
    }
}
