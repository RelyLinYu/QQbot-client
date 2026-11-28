package top.aryun.botclient

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import top.aryun.botclient.data.api.MAX_MUTE_SECONDS
import top.aryun.botclient.data.api.adminFailText
import top.aryun.botclient.data.api.clampMuteSeconds
import top.aryun.botclient.data.api.durationText
import top.aryun.botclient.data.api.rfc3339Cst

/**
 * 群管理动作的纯逻辑单测。
 *
 * 这几条都是「错了会被用户直接看到」的地方：
 *  - 时长文案写错 → 用户不知道自己在群里被禁多久；
 *  - 时长没夹住 → 平台直接报错，功能看起来是坏的；
 *  - 错误码映射错 → 用户去错的地方开权限，来回折腾。
 *
 * 注意：这些测试**不能**替代真机验证。平台是否放行取决于机器人是不是群管理员、
 * 平台侧有没有开「移除群成员」，那个只能用真实机器人跑一遍。
 */
class AdminTextTest {

    // ── rfc3339Cst：平台要绝对时间，且不认 UTC 便捷写法 ──────────────────────

    @Test
    fun `绝对时间固定按 plus8 时区输出`() {
        // 0 毫秒 = UTC 1970-01-01T00:00:00Z = 北京时间 08:00。
        assertEquals("1970-01-01T08:00:00+08:00", rfc3339Cst(0L))
    }

    @Test
    fun `时间串带的是数字偏移而不是时区名`() {
        val text = rfc3339Cst(1_700_000_000_000L)
        assertTrue("必须带 +08:00 偏移，实际=$text", text.endsWith("+08:00"))
        assertEquals(25, text.length)
    }

    // ── durationText：单位必须写清，不能是 15m ─────────────────────────────

    @Test
    fun `四个预设时长都换成人话`() {
        assertEquals("10 分钟", durationText(10L * 60))
        assertEquals("1 小时", durationText(3600L))
        assertEquals("1 天", durationText(86400L))
        assertEquals("30 天", durationText(30L * 86400))
    }

    @Test
    fun `零碎时长落到下一档单位`() {
        assertEquals("45 秒", durationText(45L))
        assertEquals("2 分钟", durationText(125L))
        assertEquals("25 小时", durationText(90000L))
    }

    // ── clampMuteSeconds：平台上限 30 天，超了必须夹住并说明 ────────────────

    @Test
    fun `超过 30 天被夹住并标记`() {
        val (capped, clamped) = clampMuteSeconds(40L * 86400)
        assertEquals(MAX_MUTE_SECONDS, capped)
        assertTrue("必须告诉调用方被夹过，回执要写明已达上限", clamped)
    }

    @Test
    fun `30 天整不被标记`() {
        val (capped, clamped) = clampMuteSeconds(MAX_MUTE_SECONDS)
        assertEquals(MAX_MUTE_SECONDS, capped)
        assertFalse(clamped)
    }

    @Test
    fun `零和负数被抬到 1 秒`() {
        assertEquals(1L, clampMuteSeconds(0L).first)
        assertEquals(1L, clampMuteSeconds(-5L).first)
    }

    // ── adminFailText：踢人两个码必须分开说 ────────────────────────────────

    @Test
    fun `WEB 端没开与群里没开要给出不同的指引`() {
        val web = adminFailText(40103011, "无权限", "移出群聊失败")
        val group = adminFailText(40103012, "无权限", "移出群聊失败")
        assertTrue("40103011 应指向 WEB 管理端，实际=$web", web.contains("WEB"))
        assertTrue("40103012 应指向群内授权，实际=$group", group.contains("群主"))
        assertTrue("两个码的提示不能一样", web != group)
    }

    @Test
    fun `白名单限制要说清楚是白名单而不是群管理员`() {
        val text = adminFailText(11253, "该接口仅白名单机器人可用", "禁言失败")
        assertTrue("必须点明白名单，否则用户会以为是群管理员没设，实际=$text", text.contains("白名单"))
    }

    @Test
    fun `未知错误码保留平台原文`() {
        val text = adminFailText(50105002, "处理失败", "移出群聊失败")
        assertTrue("平台 message 必须原样保留，否则没法搜，实际=$text", text.contains("处理失败"))
        assertTrue("错误码也要留，实际=$text", text.contains("50105002"))
    }

    @Test
    fun `平台没给 message 时退回兜底文案加错误码`() {
        val text = adminFailText(500, "", "移出群聊失败")
        assertTrue(text.contains("移出群聊失败"))
        assertTrue(text.contains("500"))
    }
}
