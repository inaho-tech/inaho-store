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
import java.io.File
import java.security.MessageDigest

data class Transfer(val id: String, val progress: Float?, val label: String)

class Installer(private val store: Store) {
    val active = MutableStateFlow<Transfer?>(null)
    val message = MutableStateFlow<String?>(null)
    val confirmation = MutableStateFlow<Intent?>(null)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    @Volatile private var call: Call? = null
    private val prefs get() = store.repo.prefs
    private val pm get() = store.packageManager

    fun cancel() {
        if (active.value?.progress != null) {
            job?.cancel()
            call?.cancel()
        }
    }

    fun start(entry: Entry, release: Release) {
        if (active.value != null) return
        val apk = release.choose(Build.SUPPORTED_ABIS)
        if (apk == null) {
            message.value = "この端末に対応する APK がありません"
            return
        }
        val id = entry.applicationId
        active.value = Transfer(id, 0f, "ダウンロード")
        job = scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val file = File(store.cacheDir, "install.apk")
                    try {
                        download(id, apk, file)
                        ensureActive()
                        active.value = Transfer(id, null, "検証中")
                        verify(id, file)
                        ensureActive()
                        active.value = Transfer(id, null, "インストール中")
                        commit(id, file)
                    } finally {
                        file.delete()
                        call = null
                    }
                }
            } catch (e: Exception) {
                message.value = if (!isActive) "キャンセルしました" else e.message ?: "インストールに失敗しました"
                active.value = null
            }
        }
    }

    private suspend fun download(id: String, apk: Apk, file: File) {
        val digest = MessageDigest.getInstance("SHA-256")
        val access = store.repo.access
        val source = if (id == store.packageName && apk.assetId != null && access.enabled)
            access.request(apk.assetId) else Request.Builder().url(apk.url).build()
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
                    active.value = Transfer(id, total.toFloat() / apk.sizeBytes, "ダウンロード")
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

    private fun commit(id: String, file: File) {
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
                check(prefs.edit().putInt("session", sessionId).commit())
                session.commit(callback.intentSender)
            }
        } catch (e: Exception) {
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
            confirmation.value = intent.getParcelableExtra(Intent.EXTRA_INTENT)
            return
        }
        prefs.edit().remove("session").apply()
        confirmation.value = null
        active.value = null
        message.value = when (status) {
            PackageInstaller.STATUS_SUCCESS -> "インストールしました"
            PackageInstaller.STATUS_FAILURE_ABORTED -> "インストールを中止しました"
            PackageInstaller.STATUS_FAILURE_STORAGE -> "空き容量が不足しています"
            else -> "インストール失敗（$status）" + intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
        }
        scope.launch { store.repo.scan() }
    }
}

class InstallResult : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        (context.applicationContext as Store).installs.result(intent)
    }
}
