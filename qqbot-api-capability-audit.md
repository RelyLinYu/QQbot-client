# QQ 机器人开放平台 API v2 能力核对结论表

数据来源：GitHub `frestoy5/QQBot` 仓库 `.api-spec/` 下三份离线规格（经 ghproxy 抓取，HTTP 200）：
`group-management.md`（17 个群管理端点）、`messages.md`（消息收发 + 富媒体 11 个端点）、`channel-menu-gateway.md`（机器人/频道/菜单/面板/网关）。
只提取文件里真实写着的接口与字段；文件里没有的一律标注「规格里未见」，不做记忆补充。

| # | 能力 | 是否支持 | 接口方法+路径 | 关键限制/备注 |
|---|---|---|---|---|
| 1 | 修改机器人自己的昵称 | **不支持**（规格里未见） | 无写入接口；唯一机器人自身资料接口是 `GET /users/@me`（只读，50 QPS） | `/users/@me` 响应含 `username`，但三份规格的端点清单里没有任何 `PATCH/PUT /users/@me`。昵称只能去平台后台改，API 改不了 |
| 2 | 修改机器人自己的头像 | **不支持**（规格里未见） | 同上，只有 `GET /users/@me` | 响应字段 `avatar`（string，「头像 URL」）只读；无上传/替换头像的接口 |
| 3 | 修改其他用户的昵称 / 群名片 | **不支持**（规格里未见） | 无 | 规格中所有用户数据接口都是 GET（群成员、黑名单、频道成员），写操作只有禁言/移除/拉黑/审批，没有 `nick`/`username` 写入字段 |
| 4 | 修改其他用户的头像 | **不支持**（规格里未见） | 无 | 同上；头像仅作为只读 URL 出现 |
| 5 | 获取单个用户（C2C）资料 | **不支持**（规格里未见专用接口） | 规格里没有 `GET /v2/users/{user_openid}` 之类的读取端点；`/v2/users/{user_openid}/*` 只有 `messages`、`stream_messages`、`files`、`upload_prepare`、`upload_part_finish` 五种写/上传用途 | 拿不到昵称/头像/真实 QQ 号。规格里唯一能取到昵称的是**群成员**接口的 `username`；唯一出现真实 QQ 号的地方是入群审批策略的 `group_ids`（QQ 群号）与 `whitelist_users`（白名单 QQ 号，字符串），与「查用户资料」无关。`union_openid`/`union_user_account` 在 `GET /users/@me` 上还需「特殊申请并配置后才会返回」 |
| 6 | 获取群成员列表 / 单个群成员详情 | **部分支持**（能力存在，但被内邀+白名单双重卡住） | `GET /v2/groups/{group_openid}/members`（60 QPM，每次最多 30 条，`cursor`→`next_cursor`）<br>`GET /v2/groups/{group_openid}/members/{member_openid}`（30 QPM） | 字段只有 `member_openid`、`username`（用户昵称）、`member_role`（`member`/`owner`/`admin`）、`bot`、`joined_at`（RFC3339）、`union_openid`。**没有头像、没有禁言状态**（禁言状态要走 `GET .../restrict_chat_setting`）。两页都带「该能力正在内邀接入中，敬请期待」＋错误码 11253「该接口仅白名单机器人可用」 |
| 7a | 群管理·获取群基本信息 | 支持（白名单） | `GET /v2/groups/{group_openid}/info`，30 QPM | 返回 `group_name`、`group_finger_memo`、`group_class_text`、`group_tags`、`group_member_num`；错误码 11253 仅白名单机器人可用 |
| 7b | 群管理·机器人群内状态 | 支持（白名单） | `GET /v2/groups/{group_openid}/bot_state`，30 QPM | 返回 `allow_proactive_msg`、`recv_msg_setting`（`all`/`only_mention`/`mention_and_context`）、`member_role`、`joined_at`；同样 11253 |
| 7c | 群管理·成员级禁言（禁言/改时长/解禁） | **部分支持** | `GET`/`POST /v2/groups/{group_openid}/restrict_chat_setting`（30 / 60 QPM） | 需「机器人需拥有群管理员身份，最大禁言时长为 30 天」；`op`=`add`/`update`/`del`，单次 ≤20 人；**只能操作普通成员，不能操作群主/管理员/机器人** |
| 7d | 群管理·全员禁言（群禁言开关） | **不支持**（只读） | `GET .../restrict_chat_setting` 返回 `global_rule.mode`（`none`/`always`/`schedule`）+ `schedule_rules` + `recurring_rules` | POST 请求体只有 `members[]`，**没有任何字段能写 `mode`/`schedule_rules`/`recurring_rules`** → 全员禁言只能看不能设 |
| 7e | 群管理·踢人 | 部分支持（内邀） | `POST /v2/groups/{group_openid}/batch_remove_members`，30 QPM | `member_openids` 单次最多 20 个，`add_to_member_blacklist` 可同时拉黑；页面写明「该能力正在内邀接入中，敬请期待」＋11253 |
| 7f | 群管理·群黑名单 | 部分支持（内邀） | `GET`/`POST /v2/groups/{group_openid}/member_blacklist`（30 / 60 QPM） | 查询字段：`union_openid`/`member_openid`/`username`/`banned_at`/`bot`；`op`=`add`/`del`，单次 ≤20；「只有在目标用户不在群中时才能加入群黑名单」；内邀＋11253 |
| 7g | 群管理·入群申请列表/审批 | 支持 | `GET .../join_request_list`（30 QPM，默认 20/最大 50）<br>`POST .../approval_join_request/{member_openid}`（60 QPM） | 需群管理员身份；`op`=`approve`/`decline`，可带 `join_request_id`、`reject_reason`、`add_to_member_blacklist` |
| 7h | 群管理·入群自动审批策略 | 支持 | `GET`/`POST /v2/groups/join_approval_strategy`、`PATCH`/`DELETE .../{strategy_id}`、`POST .../{strategy_id}/execute`、`POST .../{strategy_id}/whitelist_users`（均 60 QPM） | 「一个机器人最多 20 个策略」；`group_openids` 与 `group_ids` 二选一（各最多 100）；白名单单次 ≤10000、上限 10W；execute 异步「约 10 分钟完成」，无任务 ID 可轮询；「只有当机器人需拥有群管理员身份时，才会生效」 |
| 7i | 群管理·撤回群成员消息 | 支持（在 messages.md，不在 group-management.md） | `DELETE /v2/groups/{group_openid}/messages/{message_id}`，10 QPS | 「发送超过 2 分钟」不可撤回；权限原文：「机器人如果是群管理员，可以撤回机器人自己的消息以及普通群成员的消息……机器人如果是普通成员，只能撤回机器人自己发送的消息」 |
| 7j | 群管理·设/取消管理员 | **不支持**（规格里未见） | 无 | 17 个群管理端点里没有管理员设置接口（`member_role` 只能读） |
| 7k | 群管理·修改群名 / 群公告 | **不支持**（规格里未见） | 无 | 群管理 17 端点清单里无改名、无公告。公告只存在于**频道**场景：`POST /guilds/{guild_id}/announces`、`DELETE /guilds/{guild_id}/announces/{message_id}` |
| 8a | 发消息·文本 | 支持 | `POST /v2/users/{user_openid}/messages`、`POST /v2/groups/{group_openid}/messages`（`msg_type=0`，字段 `content`） | 单聊 100 QPS；被动回复单聊 60 分钟/4 次、群聊 5 分钟/5 次 |
| 8b | 发消息·Markdown | 支持 | `msg_type=2` + `markdown.content`（模板用 `custom_template_id`/`template_id`，两字段均标【已废弃】） | 2026/04/23 起「单聊场景、群聊场景自定义 Markdown 消息能力已开放到所有机器人均可使用，无需单独申请 Markdown 模版」；**频道场景需内邀**；单聊与频道侧「收 ❌」。Markdown 与 `content` 互斥 |
| 8c | 发消息·图片/视频/语音/文件（富媒体） | 支持 | 先上传拿 `file_info`：`POST /v2/users/{user_openid}/files`、`POST /v2/groups/{group_openid}/files`（或分片 `upload_prepare`+`upload_part_finish`），再 `msg_type=7` + `media.file_info` | 图片 png/jpg（软 20MB）、视频 mp4（软 30MB）、语音 silk（软 20MB）、文件任意（200MB），超软限降级为文件、超硬限 200MB 报错；`file_info` 有 `ttl` 会过期；单聊与群聊上传接口**不互通**；`srv_send_msg=true` 可上传即发但占主动消息频次 |
| 8d | 发消息·按钮（keyboard） | 支持（模板按钮需申请，自定义按钮内邀） | 消息体 `keyboard.id`（短形式）或 `keyboard.content.rows`（长形式） | 原文：「【申请使用】按钮模版」「【内邀开通】自定义按钮」；「最多可以发送5行按钮，每一行最多5个按钮」；`action.type` 0 跳转/1 回调/2 指令；回调需在 3 秒内 `PUT /interactions/{interaction_id}`，否则客户端一直 loading |
| 8e | 发消息·Ark 卡片 | **不支持发送**（可收） | 无可用发送字段 | 消息类型表：结构化卡片「单聊 发 ❌ / 收 ✅、群聊 发 ❌ / 收 ✅、频道 发 ❌ / 收 ❌」。请求体描述提到 `content/ark 必须全为空`，但 schema 里没有 `ark` 字段。Embed 只在频道「发 ✅」。ark 模板本身还需申请（错误码 304004「无权限使用该ARK模板」） |
| 8f | 发消息·其他 | 部分支持 | 单聊 `msg_type=6` 输入中状态（`input_notify`，最长 60s）、`message_reference` 引用回复、`POST /v2/users/{user_openid}/stream_messages` 流式（50 QPS） | `message_reference` 单聊/群聊有，流式接口无；流式仅单聊，群聊「不支持流式参数」；表情表态仅频道 |
| 9 | 获取历史消息 | **不支持**（规格里未见） | 无 | `messages.md` 全文没有任何 GET 消息列表/漫游接口；消息只有「收事件 + 发 + 撤回」三条路。通知类仅有 `GET .../member_blacklist` 等非消息列表接口 |
| 10 | 主动消息（非被动回复） | 支持，但多重限制 | 调发送接口时**不填** `msg_id`/`event_id` 即主动消息 | ①用户可在 QQ 客户端关闭「允许主动发送」→ 一律发送失败（40034105/40054013）。②单聊频控：企业/个人认证 10 qps + 20 qpm/关系 + 1000 条/用户/天；未认证 5 qps & 30 qpm。③群聊频控：60 qpm(Bot) + 20 qpm(关系) + 1000 条/群/天；未认证 30 qpm。④互动召回 `is_wakeup`：**仅单聊**，与 `msg_id`/`event_id` 互斥，对话后 30 天内 4 个周期（当天 / 1-3 天 / 3-7 天 / 7-30 天）各 1 条。⑤群侧是否可推由 `GET .../bot_state` 的 `allow_proactive_msg` 表示。⑥频道：每子频道每天 20 条、每天 2 个子频道、子频道 5 条/秒；私信 2 条/用户/天、200 条/天，且要求机器人 WebSocket 在线 |

## 对客户端产品的直接影响

1. **「改昵称 / 改头像」这类个性化功能在 QQ 群场景做不到**：机器人自己的资料只有 `GET /users/@me` 读，改别人的昵称、群名片、头像更是连读都读不到（只能读到 `username`）。想做「群名片同步」「头像墙」的，必须砍掉或改成展示群成员昵称。
2. **「查 QQ 号 / 查用户资料卡」做不了**：API v2 只给 `openid`/`member_openid`/`union_openid`，`union_*` 还要特殊申请；真实 QQ 号只在入群审批白名单里作为输入参数出现。任何依赖「显示真实 QQ 号 / 按 QQ 号搜索用户」的功能都无接口支撑。
3. **群管理面板的可用面积比想象小很多**：能做的只有禁言（≤30 天、只能动普通成员）、踢人（≤20/次、内邀+白名单）、拉黑（内邀）、审批入群、读群信息；**设管理员、改群名、发群公告、全员禁言开关全都规格里未见**（全员禁言只能读不能写）。客户端若照微信/QQ 管理端设计，会有一半按钮没有后端。
4. **能否上线取决于白名单，不取决于代码**：群基本信息、机器人群状态、群成员列表/详情、批量踢人、黑名单共 7 个端点都挂 11253「该接口仅白名单机器人可用」，其中 5 个还写「该能力正在内邀接入中」。产品排期必须把「申请权限」当前置里程碑，否则群成员列表这个最基础的能力都拿不到。
5. **「消息记录 / 聊天历史」必须自建**：平台没有历史消息接口，被动回复还有 60 分钟（单聊）/5 分钟（群）有效期与 4/5 次回复上限，主动消息又受「用户可关闭 + 1000 条/天 + 20 qpm」三重约束。客户端想显示聊天记录、做摘要/搜索，只能自己落库，且只能在收到事件的那一刻落。
