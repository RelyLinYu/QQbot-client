package top.aryun.botclient

import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import top.aryun.botclient.data.SettingsStore
import top.aryun.botclient.data.api.ApiResult
import top.aryun.botclient.data.api.QqBotApi
import top.aryun.botclient.data.auth.CredentialStore
import top.aryun.botclient.data.db.AppDatabase
import top.aryun.botclient.data.gateway.GatewayClient
import top.aryun.botclient.data.gateway.GatewayHub
import top.aryun.botclient.data.media.MediaUploader
import top.aryun.botclient.data.repo.ChatRepository

/**
 * 极简服务定位器。
 *
 * 刻意不引 DI 框架：这个应用的对象图只有 4 个节点，引 Hilt 会增加编译复杂度而收益为零。
 */
class App : Application() {

    val credentials: CredentialStore by lazy { CredentialStore(this) }

    val settings: SettingsStore by lazy { SettingsStore(this) }

    val api: QqBotApi by lazy { QqBotApi() }

    val db: AppDatabase by lazy { AppDatabase.get(this) }

    val repository: ChatRepository by lazy { ChatRepository(db) }

    val mediaUploader: MediaUploader by lazy { MediaUploader() }

    /** 网关客户端：URL 解析器注入进来，方便单测替换。 */
    private val gatewayClient: GatewayClient by lazy {
        GatewayClient(
            gatewayUrlResolver = { baseUrl, token ->
                when (val r = api.gatewayUrl(baseUrl, token)) {
                    is ApiResult.Ok -> r.value
                    is ApiResult.Err -> throw IllegalStateException("取网关失败：[${r.code}] ${r.message}")
                    is ApiResult.Net -> throw IllegalStateException("取网关失败：${r.message}")
                }
            },
        )
    }

    /**
     * 连接的唯一持有者。Service 与 ViewModel 都只通过它操作，避免回调被覆盖。
     */
    val gateway: GatewayHub by lazy {
        GatewayHub(api = api, credentials = credentials, gateway = gatewayClient)
    }

    companion object {
        lateinit var instance: App
            private set

        private const val BADGE_CHANNEL_ID = "unread_badge"
        private const val BADGE_NOTIFICATION_ID = 4801
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
    }

    /**
     * 桌面角标：Android 没有统一 API，通行做法是发一条**静默通知**并带上 number，
     * 支持角标的桌面（MIUI/华为/三星等）会显示数字或圆点，取消通知角标随之消失。
     */
    fun updateUnreadBadge(count: Int) {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (count <= 0) {
            nm.cancel(BADGE_NOTIFICATION_ID)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                BADGE_CHANNEL_ID,
                "未读汇总",
                NotificationManager.IMPORTANCE_MIN,
            ).apply {
                description = "只用于把未读数同步到桌面角标，不打扰"
                setShowBadge(true)
                setSound(null, null)
                enableVibration(false)
            }
            nm.createNotificationChannel(channel)
        }
        val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, BADGE_CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle("官机客户端")
            .setContentText("$count 条未读消息")
            .setNumber(count)
            .setBadgeIconType(if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Notification.BADGE_ICON_SMALL
            } else {
                Notification.BADGE_ICON_NONE
            })
            .setOngoing(false)
            .setAutoCancel(false)
            .build()
        runCatching { nm.notify(BADGE_NOTIFICATION_ID, notification) }
    }
}
