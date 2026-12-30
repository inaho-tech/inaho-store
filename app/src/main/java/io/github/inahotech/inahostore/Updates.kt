package io.github.inahotech.inahostore

import android.Manifest
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.lifecycle.*
import androidx.work.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

class StoreModel(app: Application) : AndroidViewModel(app) {
    private val store = app as Store
    val installs = store.installs
    private val repo = store.repo
    val snapshot = repo.snapshot
    val welcomed = MutableStateFlow(repo.prefs.getBoolean("welcome_complete",false))
    var askedNotifications: Boolean
        get() = repo.prefs.getBoolean("notifications_requested",false)
        set(value) { repo.prefs.edit().putBoolean("notifications_requested",value).apply() }

    fun finishWelcome() {
        repo.prefs.edit().putBoolean("welcome_complete",true).apply()
        welcomed.value = true
    }

    val order = MutableStateFlow(AppOrder.restore(repo.prefs.getString("order",null)))
    fun changeOrder(value: AppOrder) {
        repo.prefs.edit().putString("order",value.name).apply()
        order.value = value
    }

    val busy = MutableStateFlow(false)
    val notifications = MutableStateFlow(repo.prefs.getBoolean("notify", false))
    init {
        viewModelScope.launch { repo.scan(); refresh() }
    }
    fun scan() { viewModelScope.launch { repo.scan() } }
    fun refresh() {
        if (!busy.compareAndSet(false,true)) return
        viewModelScope.launch {
            try { repo.refresh() } finally { busy.value = false }
        }
    }
    fun beta(id: String, enabled: Boolean) {
        repo.prefs.edit().putBoolean("beta:$id",enabled).apply()
        scan()
    }
    fun notifyUpdates(enabled: Boolean) {
        repo.prefs.edit().putBoolean("notify",enabled).apply()
        notifications.value = enabled
        val manager = WorkManager.getInstance(store)
        if (enabled) {
            val request = PeriodicWorkRequestBuilder<UpdateWorker>(6,TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            manager.enqueueUniquePeriodicWork("updates",ExistingPeriodicWorkPolicy.KEEP,request)
        } else {
            manager.cancelUniqueWork("updates")
            store.getSystemService(NotificationManager::class.java).cancel(42)
        }
    }
}

class UpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as Store
        val repo = app.repo
        val prefs = repo.prefs
        if (!prefs.getBoolean("notify",false)) return Result.success()
        if (!repo.refresh()) return Result.retry()
        val manager = app.getSystemService(NotificationManager::class.java)
        if (!manager.areNotificationsEnabled() || !prefs.getBoolean("notify",false)) return Result.success()
        if (Build.VERSION.SDK_INT >= 33 && app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED) return Result.success()
        val rows = repo.snapshot.value.rows.filter { it.update &&
            prefs.getString("seen:" + it.app.applicationId,null) != it.latest?.tag }
        if (rows.isEmpty()) return Result.success()
        manager.createNotificationChannel(NotificationChannel("updates","アプリの更新",NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(app, 1, Intent(app,MainActivity::class.java)
            .setAction("updates"),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val names = rows.joinToString("、") { it.app.name + " " + it.latest?.versionName }
        manager.notify(42, Notification.Builder(app,"updates")
            .setSmallIcon(R.drawable.ic_update).setContentTitle("${rows.size} 件のアップデート")
            .setContentText(names).setStyle(Notification.BigTextStyle().bigText(names))
            .setContentIntent(open).setAutoCancel(true).build())
        val editor = prefs.edit()
        rows.forEach { editor.putString("seen:" + it.app.applicationId,it.latest?.tag) }
        editor.apply()
        return Result.success()
    }
}
