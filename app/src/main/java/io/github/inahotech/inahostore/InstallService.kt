package io.github.inahotech.inahostore

import android.annotation.SuppressLint
import android.app.*
import android.content.*
import android.os.Build
import android.os.SystemClock
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.serialization.json.Json

object InstallNotice {
    const val PROGRESS = 81
    private const val STATUS = 82
    private const val CHANNEL = "install"
    private const val ACTION = "install_confirmation"
    private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    private fun manager(ctx: Context) = ctx.getSystemService(NotificationManager::class.java)
    private fun builder(ctx: Context, channel: String, name: String): Notification.Builder {
        val important = channel == ACTION
        manager(ctx).createNotificationChannel(NotificationChannel(channel,
            if (important) "インストールの確認" else "インストールの進捗",
            if (important) NotificationManager.IMPORTANCE_DEFAULT else NotificationManager.IMPORTANCE_LOW))
        return Notification.Builder(ctx,channel)
            .setSmallIcon(R.drawable.ic_update).setContentTitle(name)
            .setContentIntent(PendingIntent.getActivity(ctx,PROGRESS,Intent(ctx,MainActivity::class.java),FLAGS))
            .setOnlyAlertOnce(true)
    }

    fun progress(ctx: Context,name: String,transfer: Transfer): Notification {
        val pct = transfer.progress?.let { (it*100).toInt() }
        val notification = builder(ctx,CHANNEL,name).setOngoing(true).setShowWhen(false)
            .setContentText(if (pct == null) transfer.label else "${transfer.label}  $pct%")
            .setProgress(100,pct ?: 0,pct == null)
        if (Build.VERSION.SDK_INT >= 31) notification.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        if (pct != null) notification.addAction(Notification.Action.Builder(
            android.graphics.drawable.Icon.createWithResource(ctx,R.drawable.ic_update),"キャンセル",
            PendingIntent.getBroadcast(ctx,PROGRESS,Intent(ctx,CancelTransfer::class.java),FLAGS)).build())
        return notification.build()
    }

    @SuppressLint("MissingPermission")
    fun show(ctx: Context,id: Int,notification: Notification) {
        if (manager(ctx).areNotificationsEnabled()) manager(ctx).notify(id,notification)
    }
    fun ready(ctx: Context,name: String) {
        val open = PendingIntent.getActivity(ctx,STATUS,Intent(ctx,MainActivity::class.java).setAction("review"),FLAGS)
        show(ctx,STATUS,builder(ctx,ACTION,name).setAutoCancel(true)
            .setContentText("ダウンロード完了 ・ タップしてインストールを確認").setContentIntent(open).build())
    }
    fun confirm(ctx: Context,session: Int,prompt: Intent,name: String) {
        val open = PendingIntent.getActivity(ctx,session,prompt.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),FLAGS)
        show(ctx,STATUS,builder(ctx,ACTION,name).setAutoCancel(true)
            .setContentText("タップしてインストールを確認してください").setContentIntent(open).build())
    }
    fun result(ctx: Context,name: String,text: String) {
        show(ctx,STATUS,builder(ctx,CHANNEL,name).setContentText(text).setAutoCancel(true).build())
    }
    fun dismiss(ctx: Context) = manager(ctx).cancel(STATUS)
}

class CancelTransfer : BroadcastReceiver() {
    override fun onReceive(context: Context,intent: Intent) {
        (context.applicationContext as Store).installs.cancel()
    }
}

class InstallService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val installer get() = (application as Store).installs
    override fun onBind(intent: Intent) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val target = intent?.getStringExtra("target")?.let { Json.decodeFromString<InstallTarget>(it) }
        if (target == null) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        val approved = intent.getBooleanExtra("approved",false)
        val name = target.name
        val initial = Transfer(target,if (approved) Phase.VERIFYING else Phase.DOWNLOADING)
        startForeground(InstallNotice.PROGRESS,InstallNotice.progress(this,name,initial))
        val prefs = (application as Store).repo.prefs
        val session = prefs.getInt("session",-1)
        if (session >= 0 && packageManager.packageInstaller.getSessionInfo(session) != null) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        InstallNotice.dismiss(this)
        val observer = scope.launch {
            var last = 0L
            var lastLabel = ""
            installer.active.filterNotNull().collect { t ->
                val now = SystemClock.elapsedRealtime()
                if (t.label != lastLabel || now - last >= 500) {
                    InstallNotice.show(this@InstallService,InstallNotice.PROGRESS,
                        InstallNotice.progress(this@InstallService,name,t))
                    last = now
                    lastLabel = t.label
                }
            }
        }
        installer.perform(target,approved) {
            observer.cancel()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf(startId)
        }
        // A redelivered download may resume setup, but never replay an approval.
        return if (approved) START_NOT_STICKY else START_REDELIVER_INTENT
    }

    override fun onTimeout(startId: Int,fgsType: Int) {
        installer.cancel()
        stopSelf()
    }
    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
