package top.aryun.botclient.data.api

/**
 * 群管理动作的文案与数值整形。
 *
 * 刻意放在这里而不是 ViewModel 里：这些都是**纯函数**，不碰网络也不碰 Android 上下文，
 * 因此可以进 JVM 单测。管理动作最容易出错的地方恰恰是「提示语说错了让人以为是权限问题」
 * 和「时长换算算错」，而这两类错误在真机上只能靠试出来，成本很高。
 */

/** 平台硬上限：禁言最多 30 天，没有「永久」。 */
const val MAX_MUTE_SECONDS: Long = 30L * 24 * 3600

/**
 * 秒 → 人话时长。
 *
 * 单位必须写清：`15m` 这种用户看不懂，回执里出现过一次就会被挑出来。
 * 只按整档换算（天 / 小时 / 分钟 / 秒），不做「1 天 3 小时」这种复合表达——
 * 实际入口只有 10 分钟 / 1 小时 / 1 天 / 30 天四个预设，复合表达纯属自找麻烦。
 */
fun durationText(seconds: Long): String = when {
    seconds >= 86400L && seconds % 86400L == 0L -> "${seconds / 86400L} 天"
    seconds >= 3600L -> "${seconds / 3600L} 小时"
    seconds >= 60L -> "${seconds / 60L} 分钟"
    else -> "$seconds 秒"
}

/** 把请求时长夹进平台允许的区间，并告诉调用方「是否被夹过」（回执要写明已达上限）。 */
fun clampMuteSeconds(seconds: Long): Pair<Long, Boolean> {
    val capped = seconds.coerceIn(1L, MAX_MUTE_SECONDS)
    return capped to (capped != seconds)
}

/**
 * 平台错误码 → 人话。
 *
 * 踢人失败的两个码含义**完全不同**（一个在群里开、一个在 WEB 管理端开），
 * 笼统回「没权限」等于让用户去两处瞎试。未知码一律保留平台原文，
 * 这样至少能凭 message 与 code 去搜文档——绝不能吞成「操作失败」。
 */
fun adminFailText(code: Int, platformMessage: String, fallback: String): String = when (code) {
    40103011 -> "【失败】踢不动：开放平台 WEB 端没开「移除群成员」"
    40103012 -> "【失败】踢不动：群主没在群里开「移除群成员」"
    // 这组群管理接口目前都要内邀白名单，普通机器人一律 11253。
    // 不把这条说清楚，用户会一直在「是不是我没给机器人管理员」上打转。
    11253 -> "【失败】该接口目前只对白名单机器人开放（11253）"
    // 未知码：平台 message 与 code 都要留。只留 message 的话用户没法搜，
    // 只留 code 的话用户看不懂，两个一起给才是能自己排查的信息。
    else -> "【失败】${platformMessage.ifBlank { fallback }}（$code）"
}
