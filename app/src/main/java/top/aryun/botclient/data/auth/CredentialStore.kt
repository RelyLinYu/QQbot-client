package top.aryun.botclient.data.auth

import android.content.Context
import android.content.SharedPreferences

/**
 * 凭证与会话的本地存储。
 *
 * 安全要求：这些值**永不出手机**。首版用私有 SharedPreferences（`allowBackup=false` 已在
 * Manifest 关掉云备份），后续可平滑换成 EncryptedSharedPreferences / Keystore 包裹，
 * 调用方只依赖 [CredentialStore] 这一个入口。
 */
class CredentialStore(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    var appId: String?
        get() = prefs.getString(KEY_APP_ID, null)?.takeIf { it.isNotBlank() }
        set(value) = prefs.edit().putString(KEY_APP_ID, value).apply()

    var appSecret: String?
        get() = prefs.getString(KEY_APP_SECRET, null)?.takeIf { it.isNotBlank() }
        set(value) = prefs.edit().putString(KEY_APP_SECRET, value).apply()

    /** resume 必需：进程被杀后靠它恢复会话，否则断线期间事件永久丢失。 */
    var sessionId: String?
        get() = prefs.getString(KEY_SESSION, null)?.takeIf { it.isNotBlank() }
        set(value) = prefs.edit().putString(KEY_SESSION, value).apply()

    var seq: Int
        get() = prefs.getInt(KEY_SEQ, -1)
        set(value) = prefs.edit().putInt(KEY_SEQ, value).apply()

    val seqOrNull: Int? get() = seq.takeIf { it >= 0 }

    fun saveSession(sessionId: String?, seq: Int?) {
        prefs.edit()
            .putString(KEY_SESSION, sessionId)
            .putInt(KEY_SEQ, seq ?: -1)
            .apply()
    }

    /** 只清凭证 + 会话；保留界面偏好。 */
    fun clear() = prefs.edit().clear().apply()

    /** 给 UI 展示用的掩码，避免整串 secret 出现在屏幕上。 */
    fun maskedSecret(): String {
        val s = appSecret ?: return ""
        return if (s.length <= 8) "••••" else s.take(4) + "••••" + s.takeLast(2)
    }

    private companion object {
        const val PREFS = "guanji.credentials"
        const val KEY_APP_ID = "app_id"
        const val KEY_APP_SECRET = "app_secret"
        const val KEY_SESSION = "session_id"
        const val KEY_SEQ = "seq"
    }
}
