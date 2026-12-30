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
        UpdateNotice.scheduleIfEnabled(store)
        viewModelScope.launch { repo.scan(); checkCatalog(automatic = true) }
    }
    fun scan() { viewModelScope.launch { repo.scan() } }
    fun refresh() = checkCatalog(automatic = false)
    private fun checkCatalog(automatic: Boolean) {
        if (!busy.compareAndSet(false,true)) return
        viewModelScope.launch {
            try {
                if (repo.refresh(manual = !automatic)) UpdateNotice.sync(store,automatic,periodic = false)
            } finally { busy.value = false }
        }
    }
    fun beta(id: String, enabled: Boolean) {
        repo.prefs.edit().putBoolean("beta:$id",enabled).apply()
        scan()
    }
    fun notifyUpdates(enabled: Boolean) {
        repo.prefs.edit().putBoolean("notify",enabled).apply()
        notifications.value = enabled
        if (enabled) {
            UpdateNotice.scheduleIfEnabled(store)
        } else {
            WorkManager.getInstance(store).cancelUniqueWork("updates")
            UpdateNotice.cancel(store)
        }
    }
}

class UpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as Store
        if (!app.repo.prefs.getBoolean("notify",false)) return Result.success()
        if (!app.repo.refresh()) return Result.retry()
        UpdateNotice.sync(app,automatic = true,periodic = true)
        return Result.success()
    }
}

internal fun updateKey(rows: List<Listing>) = rows.filter { it.update }
    .map { it.app.applicationId + "@" + it.latest!!.tag }.sorted().joinToString("\n")

internal fun shouldNotify(key: String, previous: String?, periodic: Boolean): Boolean =
    key.isNotEmpty() && (periodic || key != previous)

object UpdateNotice {
    private const val ID = 42
    private const val LAST = "lastUpdateNotice"

    fun scheduleIfEnabled(app: Store) {
        if (!app.repo.prefs.getBoolean("notify",false)) return
        val request = PeriodicWorkRequestBuilder<UpdateWorker>(6,TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(app).enqueueUniquePeriodicWork("updates",ExistingPeriodicWorkPolicy.KEEP,request)
    }

    @Synchronized
    fun cancel(app: Store) {
        app.getSystemService(NotificationManager::class.java).cancel(ID)
        app.repo.prefs.edit().remove(LAST).apply()
    }

    @Synchronized
    fun sync(app: Store, automatic: Boolean, periodic: Boolean = false) {
        val prefs = app.repo.prefs
        if (!prefs.getBoolean("notify",false)) return
        val rows = app.repo.snapshot.value.rows.filter { it.update }
        val key = updateKey(rows)
        if (rows.isEmpty()) return cancel(app)
        val manager = app.getSystemService(NotificationManager::class.java)
        if (!manager.areNotificationsEnabled()) return
        if (Build.VERSION.SDK_INT >= 33 && app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED) return
        val previous = prefs.getString(LAST,null)
        val showing = manager.activeNotifications.any { it.id == ID }
        // A periodic check can restore a dismissed reminder. Opening the store
        // from the notification must not immediately post the same alert again.
        if (showing && previous == key) return
        if (!showing && (!automatic || !shouldNotify(key,previous,periodic))) return
        manager.createNotificationChannel(NotificationChannel("updates","アプリの更新",NotificationManager.IMPORTANCE_DEFAULT))
        if (manager.getNotificationChannel("updates")?.importance == NotificationManager.IMPORTANCE_NONE) return
        val open = PendingIntent.getActivity(app, 1, Intent(app,MainActivity::class.java)
            .setAction("updates"),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val names = rows.joinToString("、") { it.app.name + " " + it.latest?.versionName }
        manager.notify(ID, Notification.Builder(app,"updates")
            .setSmallIcon(R.drawable.ic_update).setContentTitle("${rows.size} 件のアップデート")
            .setContentText(names).setStyle(Notification.BigTextStyle().bigText(names))
            .setOnlyAlertOnce(!automatic).setContentIntent(open).setAutoCancel(true).build())
        prefs.edit().putString(LAST,key).apply()
    }
}
