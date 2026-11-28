package top.aryun.botclient

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import top.aryun.botclient.data.ChatRecordParser

/**
 * 测试样本全部来自真机（用户点「复制原文」回传的文本），不是我自己编的格式。
 * 之前就是因为拿自造样本当证据，单测全绿但用户那边照样坏。
 */
class ChatRecordParserTest {

    /** 真机文字记录：内容在前、发送者在后，中间空行；平台把它整份重复了一遍（1,2,3,1,2,3）。 */
    private val textRecord = """
        [群聊的聊天记录]
        === 消息 1 ===
        [消息内容] 三条消息测试，第一条1/3
        [发送者] 张三

        === 消息 2 ===
        [消息内容] 三条消息测试，第二条2/3
        [发送者] 张三

        === 消息 3 ===
        [消息内容] 三条消息测试，第三条3/3
        [发送者] 张三

        === 消息 4 ===
        [消息内容] 三条消息测试，第一条1/3
        [发送者] 张三

        === 消息 5 ===
        [消息内容] 三条消息测试，第二条2/3
        [发送者] 张三

        === 消息 6 ===
        [消息内容] 三条消息测试，第三条3/3
        [发送者] 张三
    """.trimIndent()

    /** 真机图片记录：整份重复一遍，附件字段全挤在一行（类型/文件名/尺寸/大小/URL）。 */
    private val imageRecord = """
        [群聊的聊天记录]
        === 消息 1 ===
        [发送者] 张三
        [附件1] 类型:图片 文件名:374BFF1193996D542DEE8FBCE3BC6A7C.jpg 尺寸:1254x1254 大小:282.9KB URL:https://multimedia.nt.qq.com.cn/download?appid=1407&fileid=EhSiuZQiRcOKh_lGMbZkKzh00vqwwxib1xEg_woo4_GG1PykmAMyBHByb2RQgL2jAVoQ5whCR93b9R318RJHoS8dlHoCwUCCAQJneg&rkey=CAMSMB7kr-7SfFhXUUecc_Y6_zwIog9lUZc9TlsGGSBk7TWApRyOZmv4P8UlCqVeoz-JUA&spec=0

        === 消息 2 ===
        [发送者] 张三
        [附件1] 类型:图片 文件名:39819E414F094067B00C6B8E00DCCBCD.jpg 尺寸:1254x1254 大小:336.3KB URL:https://multimedia.nt.qq.com.cn/download?appid=1407&fileid=EhRdwoNkVVpmUbDj4csztW6bzGBsYBiQghUg_woo9YGT1PykmAMyBHByb2RQgL2jAVoQbmhy75kZnxHiMbR0rRsMr3oC5tmCAQJneg&rkey=CAQSMOx4NTAnZAtvnEV8OEc5RhDVDfTqDygfFUtQoAxXdFfgu1GuM5EVspnk0JcVpQ_ovQ&spec=0

        === 消息 3 ===
        [发送者] 张三
        [附件1] 类型:图片 文件名:982ED14862AF79A841480E10CB5EAFCD.jpg 尺寸:1078x1078 大小:195.9KB URL:https://multimedia.nt.qq.com.cn/download?appid=1407&fileid=EhQsCQScC-7PhQADi1XRXXiNJWc00Bj_ngwg_woo0LeF1PykmAMyBHByb2RQgL2jAVoQqxeMYH2-Wq2jXmicfd70p3oC73CCAQJneg&rkey=CAESMM5mJITMMuIqPOXfhAwZBLwZa1G6RztouEgi25qMdBTSOSG4SdxZc4Gow2lzvzLS1Q&spec=0

        === 消息 4 ===
        [发送者] 张三
        [附件1] 类型:图片 文件名:374BFF1193996D542DEE8FBCE3BC6A7C.jpg 尺寸:1254x1254 大小:282.9KB URL:https://multimedia.nt.qq.com.cn/download?appid=1407&fileid=EhSiuZQiRcOKh_lGMbZkKzh00vqwwxib1xEg_woo4_GG1PykmAMyBHByb2RQgL2jAVoQ5whCR93b9R318RJHoS8dlHoCwUCCAQJneg&rkey=CAISMOuz0yeTyRD7LuJ7R8NHnPnjqNOVgg_IzS09Z9ypsjnzz-d9jhargemakJi7tpLwyw&spec=0

        === 消息 5 ===
        [发送者] 张三
        [附件1] 类型:图片 文件名:39819E414F094067B00C6B8E00DCCBCD.jpg 尺寸:1254x1254 大小:336.3KB URL:https://multimedia.nt.qq.com.cn/download?appid=1407&fileid=EhRdwoNkVVpmUbDj4csztW6bzGBsYBiQghUg_woo9YGT1PykmAMyBHByb2RQgL2jAVoQbmhy75kZnxHiMbR0rRsMr3oC5tmCAQJneg&rkey=CAQSMOx4NTAnZAtvnEV8OEc5RhDVDfTqDygfFRYtrxwzidpSYUkM6F_a_YEKndplLS1OmA&spec=0

        === 消息 6 ===
        [发送者] 张三
        [附件1] 类型:图片 文件名:982ED14862AF79A841480E10CB5EAFCD.jpg 尺寸:1078x1078 大小:195.9KB URL:https://multimedia.nt.qq.com.cn/download?appid=1407&fileid=EhQsCQScC-7PhQADi1XRXXiNJWc00Bj_ngwg_woo0LeF1PykmAMyBHByb2RQgL2jAVoQqxeMYH2-Wq2jXmicfd70p3oC73CCAQJneg&rkey=CAMSMB7kr-7SfFhXUUecc_Y6_zwIog9lUZc9TmibkSJIRm4XKscNYhNHoe8MAOIkMZXBVw&spec=0
    """.trimIndent()

    /** 老样本形态：附件字段拆成多行，且名字用「名:」、元信息被硬换行切断。 */
    private val legacyMultilineImageRecord = """
        [群聊的聊天记录]
        === 消息 1 ===
        [发送者] 张三
        [附件1] 类型:图片 文件
        名:374BFF1193996D542DEE8FBCE3BC6A7C.jpg 尺
        寸:1254x1254 大小:282.9KB
        URL:https://multimedia.nt.qq.com.cn/download?appid=
        1407&fileid=EhSiuZQiRcOKh&spec=0
    """.trimIndent()

    @Test
    fun textRecordIsCollapsedToThree() {
        val record = ChatRecordParser.parse(textRecord)
        assertNotNull(record)
        assertEquals(3, record!!.entries.size)
        assertEquals("三条消息测试，第一条1/3", record.entries[0].content)
        assertEquals("张三", record.entries[0].sender)
        assertEquals("三条消息测试，第三条3/3", record.entries[2].content)
    }

    @Test
    fun imageRecordIsCollapsedToThreeImages() {
        val record = ChatRecordParser.parse(imageRecord)
        assertNotNull("图片型记录必须能解析出来", record)
        assertEquals("3 张图被平台写了两遍，应合并成 3 条", 3, record!!.entries.size)
        record.entries.forEachIndexed { index, entry ->
            assertEquals("张三", entry.sender)
            assertEquals(1, entry.attachments.size)
            assertTrue(entry.attachments[0].isImage)
            assertTrue(entry.attachments[0].url.startsWith("https://multimedia.nt.qq.com.cn/download"))
            assertTrue(entry.attachments[0].url.endsWith("spec=0"))
            assertTrue("第 $index 条的文件名不该为空", entry.attachments[0].fileName.endsWith(".jpg"))
        }
        assertEquals("374BFF1193996D542DEE8FBCE3BC6A7C.jpg", record.entries[0].attachments[0].fileName)
    }

    @Test
    fun legacyMultilineAttachmentStillParses() {
        val record = ChatRecordParser.parse(legacyMultilineImageRecord)
        assertNotNull(record)
        assertEquals(1, record!!.entries.size)
        val attachment = record.entries[0].attachments.single()
        assertEquals("374BFF1193996D542DEE8FBCE3BC6A7C.jpg", attachment.fileName)
        assertTrue("URL 被换行时也要拼回完整地址，实际是：${attachment.url}", attachment.url.endsWith("spec=0"))
    }

    @Test
    fun plainTextIsNotMistakenForRecord() {
        assertEquals(null, ChatRecordParser.parse("你好呀，今天吃什么"))
        assertEquals(null, ChatRecordParser.parse("[消息内容] 只是随手打的字"))
    }

    /** 卡片消息重复时字段换行顺序不同，也要能合并（真机 8 条其实只有 4 条）。 */
    @Test
    fun doubledCardRecordWithReorderedLinesIsCollapsed() {
        val text = """
            [群聊的聊天记录]
            === 消息 1 ===
            [发送者] 张三
            [消息内容] [卡片消息] 图文H5
            摘要: [分享]QQ会员 - QQ号码站
            desc: QQ号码站 QQ靓号站
            jump_url: https://haoma.qq.com/usercenter.html
            title: QQ会员 - QQ号码站

            === 消息 2 ===
            [发送者] 张三
            [消息内容] [卡片消息] 图文H5
            摘要: [分享]QQ会员 - QQ号码站
            title: QQ会员 - QQ号码站
            desc: QQ号码站 QQ靓号站
            jump_url: https://haoma.qq.com/usercenter.html
        """.trimIndent()
        val record = ChatRecordParser.parse(text)
        assertNotNull(record)
        assertEquals(1, record!!.entries.size)
    }

    /** 嵌套记录：平台只给「卡片消息 摘要:[聊天记录]」，两半一样也要合并成 1 条。 */
    @Test
    fun nestedRecordCardIsCollapsedToSingle() {
        val text = """
            [群聊的聊天记录]
            === 消息 1 ===
            [发送者] 张三
            [消息内容] [卡片消息] 合并转发消息
            摘要: [聊天记录]
            [消息类型] 卡片消息

            === 消息 2 ===
            [发送者] 张三
            [消息内容] [卡片消息] 合并转发消息
            摘要: [聊天记录]
            [消息类型] 卡片消息
        """.trimIndent()
        val record = ChatRecordParser.parse(text)
        assertNotNull(record)
        assertEquals(1, record!!.entries.size)
    }

    /**
     * 真机样本（用户截图回传）：聊天记录里夹着一条「引用消息」。
     *
     * 记录文本把它摊平了：正文 → `[关联消息]` → `--- 第1条 ---` → 被引用内容 → `[消息类型] 引用消息`。
     * 不拆出来的话，用户看到的就是一坨标记混在正文里。
     */
    @Test
    fun quotedMessageInsideRecordIsSplitOut() {
        val text = """
            [群聊的聊天记录]
            === 消息 1 ===
            [消息内容] 想穷就穷，想惨就惨
            [发送者] 张三

            === 消息 2 ===
            [消息内容] 引用！
            [关联消息]
            --- 第1条 ---
            想穷就穷，想惨就惨
            [消息类型] 引用消息
            [发送者] 张三
        """.trimIndent()

        val record = ChatRecordParser.parse(text)
        assertNotNull(record)
        val entries = record!!.entries
        assertEquals(2, entries.size)
        // 第一条是普通文字，没有引用块。
        assertEquals("想穷就穷，想惨就惨", entries[0].content)
        assertEquals(null, entries[0].quoted)
        // 第二条：正文只剩「引用！」，被引用内容单独拆出去。
        assertEquals("引用！", entries[1].content)
        assertEquals("想穷就穷，想惨就惨", entries[1].quoted)
    }

    /** 只有引用、自己一个字不说，也是合法的一条（QQ 里确实能这么发）。 */
    @Test
    fun quotedOnlyMessageStillCountsAsEntry() {
        val quotedBody = "你打开飞机场昆虫记聚聚"
        val text = """
            [群聊的聊天记录]
            === 消息 1 ===
            [消息内容] $quotedBody
            [发送者] 张三

            === 消息 2 ===
            [关联消息]
            --- 第1条 ---
            $quotedBody
            [消息类型] 引用消息
            [发送者] 张三
        """.trimIndent()

        val record = ChatRecordParser.parse(text)
        assertNotNull(record)
        assertEquals(2, record!!.entries.size)
        assertEquals(quotedBody, record.entries[1].quoted)
        assertEquals("", record.entries[1].content)
    }
}
