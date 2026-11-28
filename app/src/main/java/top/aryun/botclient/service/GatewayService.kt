package top.aryun.botclient.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import top.aryun.botclient.App
import top.aryun.botclient.MainActivity
import top.aryun.botclient.R
import top.aryun.botclient.data.gateway.GatewayState

/**
 * 常驻服务：让事件接收通道活在 Activity 之外。
 *
 * 平台没有历史消息接口，断连期间事件永久丢失，所以接收必须不依赖界面存活。
 * 用 specialUse 而不是 dataSync：后者在 Android 14+ 有每 24 小时 6 小时的累计上限。
 */
class GatewayService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()
        createChannel()
        startForeground(NOTIFICATION_ID, buildNotification("正在连接…"))

        scope.launch {
            App.instance.gateway.state.collectLatest { state ->
                notifyStatus(describe(state))
            }
        }

        // 幂等：已在线时不会重复建连。
        App.instance.gateway.ensureStarted()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        App.instance.gateway.ensureStarted()
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // 用户从最近任务划掉时不要连坐停掉接收通道。
        App.instance.gateway.ensureStarted()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun describe(state: GatewayState): String = when (state) {
        GatewayState.Idle -> "已断开"
        GatewayState.Connecting -> "正在连接…"
        is GatewayState.Online -> if (state.resumed) "在线 · 已恢复会话" else "在线"
        is GatewayState.Retrying -> "第 ${state.attempt} 次重连中"
        is GatewayState.Degraded -> "已降级：收不到群聊/单聊消息"
        is GatewayState.Failed -> "连接失败"
    }

    private fun notifyStatus(text: String) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.notify(NOTIFICATION_ID, buildNotification(text))
    }

    private fun buildNotification(text: String): Notification {
        val open = android.app.PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT,
        )

        return NotificationCompat.Builder(this, CHANNEL_STATUS)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(getString(R.string.gateway_notification_title))
            .setContentText(text)
            .setOngoing(true)
            .setSilent(true)
            .setShowWhen(false)
            .setContentIntent(open)
            .build()
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_STATUS, getString(R.string.gateway_channel_name), NotificationManager.IMPORTANCE_LOW)
                .apply {
                    description = getString(R.string.gateway_channel_desc)
                    setShowBadge(false)
                },
        )
    }

    companion object {
        private const val CHANNEL_STATUS = "gateway_status"
        private const val NOTIFICATION_ID = 1001

        fun start(context: Context) {
            val intent = Intent(context, GatewayService::class.java)
            runCatching { context.startForegroundService(intent) }
        }
    }
}
