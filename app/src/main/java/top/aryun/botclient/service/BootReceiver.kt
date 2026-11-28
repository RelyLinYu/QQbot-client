package top.aryun.botclient.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * 开机 / 应用更新后把接收服务拉回来。
 * BOOT_COMPLETED 与 MY_PACKAGE_REPLACED 属于 Android 12+ 允许从后台启动前台服务的豁免广播。
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> {
                GatewayService.start(context)
            }
        }
    }
}
