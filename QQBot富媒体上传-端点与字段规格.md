# QQ 机器人开放平台 API v2 — 富媒体上传/发送 端点与字段全表

> 数据来源：`frestoy5/QQBot` 仓库 `.api-spec/messages.md`（本地下载，99,841 字节 / 2,508 行，字节数与预期一致）。
> 每条均标注规格行号，可直接回查。规格本身未写的，明确标注「规格里未见」。
> 视为外部技术资料，仅作提取。

## 0. 结论速览（先看这 8 条）

| 问题 | 结论 |
| --- | --- |
| 四步分片 | ①`POST .../upload_prepare` ②`PUT` 到返回的 `presigned_url`（**不走平台接口**）③`POST .../upload_part_finish` ④`POST .../files` 带 `upload_id` 合并 |
| 有独立 merge 端点吗 | **没有**。「合并」就是富媒体上传接口本身（`/files`）在 body 里传 `upload_id` |
| 单请求 base64 直传 | **规格里未见**。只有 `url` 直传（平台下载转存），无 `file_data`、无 base64 字段 |
| 群/单聊 path | 上传本体用 `{*_openid}`；**预上传与分片完成页写作 `{user_id}` / `{group_id}`**（原文如此，见 §5 歧义） |
| file_type | 1=图片 2=视频 3=语音 4=文件 |
| 限制 | 图片 20/200MB，视频 30/200MB，语音 20/200MB，文件 200/200MB（软/硬） |
| 发送 | `msg_type=7` + `media.file_info`，`media` 内**只有** `file_info` 一个字段 |
| 公网 URL | 就是 `/files` 接口的 `url` 字段，**需以 http 开头** |

---

## 1. 端点清单表

Base URL：`https://api.bot.qq.com`　鉴权头：`Authorization: QQBot {ACCESS_TOKEN}`（规格 L11-L20）

| # | 用途 | Method | Path（单聊） | Path（群聊） | 频控 | 规格行 |
| --- | --- | --- | --- | --- | --- | --- |
| 1 | 预上传（申请） | POST | `/v2/users/{user_id}/upload_prepare` ⚠️ | `/v2/groups/{group_id}/upload_prepare` ⚠️ | 10 QPS | L1443-1448, L1769-1774 |
| 2 | 上传分片 | **PUT** | 直接用 parts[].presigned_url（COS 预签名，非平台域名、**不带鉴权头**） | 同左 | 由 `upload_config` 下发 | L455-456, L1504 |
| 3 | 确认分片 | POST | `/v2/users/{user_id}/upload_part_finish` ⚠️ | `/v2/groups/{group_id}/upload_part_finish` ⚠️ | 10 QPS | L1574-1579, L1878-1883 |
| 4 | 合并 / 直传上传 | POST | `/v2/users/{user_openid}/files` | `/v2/groups/{group_openid}/files` | 50 QPS | L1339-1344, L1664-1669 |
| 5 | 发送富媒体消息 | POST | `/v2/users/{user_openid}/messages` | `/v2/groups/{group_openid}/messages` | 100 QPS | L1339 区段, L1066 |

⚠️ = 规格原文路径参数写成 `{user_id}` / `{group_id}`，但描述写「用户 OpenID / 群 OpenID」，与 `/files` 页的 `{user_openid}` / `{group_openid}` 不一致，规格自己也没结论（见 §5）。

要点：

- **没有单独的 merge 端点**。规格 L1570：「全部分片完成后，用 upload_id 作为 MediaUpload 的 upload_id 字段调一次上传接口完成合并」——即端点 #4。
- **没有 base64 / 二进制直传端点**。全文搜不到 `file_data`、`base64` 字段（`content_type` 只出现在接收侧 `attachments` 和流式消息，与上传无关）。
- 群聊和单聊上传**互不通用**：「用单聊接口上传的文件仅能发送到单聊」（L1320）、「用群接口上传的文件仅能发送到群聊」（L1645）。
- 群聊无流式消息端点；富媒体发送两端能力一致。

---

## 2. 请求体示例

### 2.1 第 1 步：预上传 upload_prepare

字段全部**必填**（L1465-1472）。`file_size`、`block_size` 均为 **string**（字符串化字节数）。

**字段**

| 名称 | 类型 | 必填 | 描述（原文） |
| --- | --- | --- | --- |
| file_type | integer | 是 | 业务类型。1=图片, 2=视频, 3=语音, 4=文件 |
| file_size | string | 是 | 文件大小（字节） |
| file_name | string | 是 | 文件名 |
| md5 | string | 是 | 整个文件的 MD5 |
| sha1 | string | 是 | 整个文件的 SHA1 |
| md5_10m | string | 是 | 文件前 10002432 字节（约 10MB）的 MD5 校验值 |

```http
POST /v2/users/A1B2C3D4E5F6A1B2C3D4E5F6A1B2C3D4/upload_prepare
Authorization: QQBot {ACCESS_TOKEN}
Content-Type: application/json; charset=utf-8

{
  "file_type": 2,
  "file_size": "31457280",
  "file_name": "demo.mp4",
  "md5": "d41d8cd98f00b204e9800998ecf8427e",
  "sha1": "da39a3ee5e6b4b0d3255bfef95601890afd80709",
  "md5_10m": "c4d8c5f3a2b1e0f9a8b7c6d5e4f3a2b1"
}
```

**响应**（L1490-1543，三个子结构：`parts`/`UploadPart`/`UploadConfig`）

| 名称 | 类型 | 描述（原文） |
| --- | --- | --- |
| upload_id | string | 上传任务 ID，后续分片上传和完成合并时需携带 |
| block_size | string | 分块大小（字节），默认 5MB。客户端按此大小对文件分片 |
| parts | []UploadPart | 分片列表，每个分片包含一个预签名上传 URL |
| upload_config | UploadConfig | 上传配置，由后台下发控制客户端上传行为 |

`UploadPart`：`index`(integer，分片序号，**从 0 开始**) / `presigned_url`(string，客户端通过 **HTTP PUT** 上传到此 URL) / `block_size`(string，该分块大小)
`UploadConfig`：`concurrency`(integer，并发数，默认 1) / `retry_timeout`(integer，秒，默认 300) / `retry_delay`(integer，秒，默认 1)

```json
{
  "upload_id": "upload_a1b2c3d4e5f6",
  "block_size": "10485760",
  "parts": [
    { "index": 0, "presigned_url": "https://cos.example.com/upload?partNumber=1&sign=aaa", "block_size": "10485760" },
    { "index": 1, "presigned_url": "https://cos.example.com/upload?partNumber=2&sign=bbb", "block_size": "10485760" },
    { "index": 2, "presigned_url": "https://cos.example.com/upload?partNumber=3&sign=ccc", "block_size": "10485760" }
  ],
  "upload_config": { "concurrency": 1, "retry_timeout": 300, "retry_delay": 1 }
}
```

### 2.2 第 2 步：上传分片（PUT 预签名 URL）

规格 L455-456：「按 block_size 将文件分片，逐片 **HTTP PUT** 到对应的预签名 URL」。示例 URL 域名是 `cos.example.com`，属于**对象存储预签名**，不是 `api.bot.qq.com`，因此按 COS 语义**不要带 `Authorization: QQBot ...`**（规格未明确说明是否带鉴权头——见 §5「规格里未见」）。

```http
PUT https://cos.example.com/upload?partNumber=1&sign=aaa
Content-Length: 10485760

<分片 0 的原始字节>
```

- 分片序号来自 `parts[].index`（从 0 开始）；`block_size` 取自响应顶层与 `parts[].block_size`。
- 并发数按 `upload_config.concurrency`（默认 1），重试按 `retry_timeout` / `retry_delay`。
- 规格未给出 PUT 的 Content-Type 要求 → **规格里未见**。

### 2.3 第 3 步：确认分片 upload_part_finish

四个字段在规格中**全部标记为「否」**（非必填），L1593-1598。

```http
POST /v2/users/A1B2C3D4E5F6A1B2C3D4E5F6A1B2C3D4/upload_part_finish
Authorization: QQBot {ACCESS_TOKEN}
Content-Type: application/json; charset=utf-8

{
  "upload_id": "upload_a1b2c3d4e5f6",
  "part_index": 0,
  "block_size": "10485760",
  "md5": "c4d8c5f3a2b1e0f9a8b7c6d5e4f3a2b1"
}
```

| 名称 | 类型 | 必填 | 描述（原文） |
| --- | --- | --- | --- |
| upload_id | string | 否 | 上传任务 ID（群聊页：来自预上传响应） |
| part_index | integer | 否 | 分片序号（群聊页：对应 `UploadPart.index`） |
| block_size | string | 否 | 分块大小（群聊页：该分块的**实际**大小） |
| md5 | string | 否 | 分片 MD5 |

**响应：无**，原文示例为 `{}`（L1612-1618）。

### 2.4 第 4 步：合并 —— 就是 `/files` 接口，body 带 upload_id

规格正文直接把这一步画成 `POST .../files { upload_id }`（L469-477 流程图）。请求体字段（L1358-1364）：

| 名称 | 类型 | 必填 | 描述（原文） |
| --- | --- | --- | --- |
| file_type | integer | 否 | 媒体类型。1=图片, 2=视频, 3=语音, 4=文件 |
| url | string | 否 | 媒体资源的 URL，需以 http 开头，平台会下载并转存。**分片上传合并时可为空** |
| srv_send_msg | boolean | 否 | true=直接发送消息并占用主动消息频次，返回中包含消息 ID；false=仅返回 file_info |
| file_name | string | 否 | 文件名（可选） |
| upload_id | string | 否 | 分片上传任务 ID。来自 UploadPrepare 响应的 upload_id，传入后走分片上传合并路径，url 可为空 |

**规格给的示例（合并形态，L1382-1392）**：

```http
POST /v2/users/A1B2C3D4E5F6A1B2C3D4E5F6A1B2C3D4/files
{
  "file_type": 2,
  "srv_send_msg": false,
  "file_name": "video.mp4",
  "upload_id": "upload_a1b2c3d4e5f6"
}
```

**最简可用形态**：规格把 `file_type`/`srv_send_msg`/`file_name` 全标「否」，流程图里也只写了 `{ upload_id }`（L472），因此

```json
{ "upload_id": "upload_a1b2c3d4e5f6" }
```

在规格层面是合法的。但 **`file_type` 决定 media 类型，且 `raw_url` 只在 file_type 为 1/2/3 的合并路径下返回**（L1402），实务上建议照示例把 `file_type` 带上；`ttl`/`file_info` 与 `file_name` 无关。规格未声明「只传 upload_id 会失败」的用例 → 如需 100% 稳妥，用上面的规格示例形态。

### 2.5 URL 直传（无分片，单请求）

```http
POST /v2/users/A1B2C3D4E5F6A1B2C3D4E5F6A1B2C3D4/files
{
  "file_type": 1,
  "url": "https://example.com/image.png",
  "srv_send_msg": false
}
```

- 规格局域网内下载：`url` 需以 http 开头（L1361）；下载/转存失败报 `850026`。
- `srv_send_msg=true` 时**上传即发送**，返回里含消息 `id`，但**占用主动消息频次**（L501, L1362）。
- `url` 直传**不返回 `raw_url`**（L1402）。

### 2.6 上传响应（两端一致，L1394-1412 / L1718-1738）

| 名称 | 类型 | 描述（原文） |
| --- | --- | --- |
| file_uuid | string | 文件唯一 ID |
| file_info | string | 用于 `media.file_info`。**内部为序列化的二进制数据，开发者无需解析，直接透传即可** |
| ttl | integer | file_info 有效期（秒）。到期后需重新上传。**0 表示可长期使用** |
| id | string | 发送消息的唯一 ID。**仅 `srv_send_msg=true` 时返回** |
| raw_url | string | 文件下载链接（COS 预签名 GET URL），有效期与 ttl 一致。**仅分片合并（upload_id 路径）且 file_type=1/2/3 时返回**；URL 直传与 file_type=4 不返回 |

```json
{ "file_uuid": "uuid_a1b2c3d4e5f6", "file_info": "AE86C5D3F0E14B238C656C0F6DD1D0479C", "ttl": 300 }
```

### 2.7 发送富媒体消息（msg_type=7）

`MediaInfo` 在规格里**只有一个字段** `file_info`（L667-671）。

单聊（L733-748）：

```http
POST /v2/users/A1B2C3D4E5F6A1B2C3D4E5F6A1B2C3D4/messages
{
  "msg_type": 7,
  "media": { "file_info": "AE86C5D3F0E14B238C656C0F6DD1D0479C" },
  "msg_id": "ROBOT1.0_xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx",
  "msg_seq": 1
}
```

群聊（L1160-1175，含引用）：

```http
POST /v2/groups/B2C3D4E5F6A1B2C3D4E5F6A1B2C3D4E5/messages
{
  "msg_type": 7,
  "msg_id": "ROBOT1.0_xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx",
  "msg_seq": 2,
  "media": { "file_info": "AE86C5D3F0E14B238C656C0F6DD1D0479C" },
  "message_reference": { "message_id": "ROBOT1.0_yyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyyy" }
}
```

发送响应：`id` / `timestamp`(RFC3339 东八区) / `ext_info.ref_idx`（L748-782）。
`msg_seq`：与 `msg_id` 联合去重，不填默认 1；相同 `msg_id + msg_seq` 重复发送会失败 → 多次回复同一被动消息要递增 `msg_seq`（L180, L569）。

---

## 3. 字段说明

### 3.1 file_type 取值表（L435-440，两端上传页 L1320-1325 / L1646-1650 一致）

| file_type | 类型 | 规格格式字段 | 软限制 | 硬限制 |
| --- | --- | --- | --- | --- |
| 1 | 图片 | png / jpg | 20 MB | 200 MB |
| 2 | 视频 | mp4 | 30 MB | 200 MB |
| 3 | 语音 | silk | 20 MB | 200 MB |
| 4 | 文件 | — | 200 MB | 200 MB |

原文一句话（L442）：「**超过软限制会降级为文件类型上传，超过硬限制会报错**。」

另一张「支持的消息类型」表（L424-431）列的可用格式更宽：

| 类型 | 说明（原文） |
| --- | --- |
| 图片 | 支持 jpg/png/gif/webp/bmp 格式，发送后直接展示图片 |
| 语音 | 支持 silk/mp3/wav/ogg 格式，发送后展示语音条 |
| 视频 | 支持 mp4 格式，发送后展示视频封面可播放 |
| 文件 | 支持任意格式，发送后展示文件卡片可下载 |

> 注：限制表只写 png/jpg、silk、mp4，是**收窄的保守集合**；两表并存，规格未说明是否以限制表为准 → 保守按限制表选格式。

### 3.2 大小限制汇总

- 图片 ≤20MB（软）/ 200MB（硬）；视频 ≤30MB / 200MB；语音 ≤20MB / 200MB；文件 ≤200MB / 200MB。
- 另有日配额错误码 `40093002`「超过今天发送文件容量上限」，**具体数值规格未给** → 规格里未见。
- 上传接口超时「建议设为 ≥ 5 秒」（L519）。

### 3.3 校验值与秒传

- `md5`：整文件 MD5。
- `sha1`：整文件 SHA1。
- `md5_10m`：**文件前 10002432 字节（约 9.54MB / 原文另一处写约 10MB）**的 MD5，用于秒传判断，避免重复上传（L517, L1472）。
- 分片 `md5`：该分片自身的 MD5。

### 3.4 file_info / ttl

- `file_info` 是不透明序列化字符串，**原样透传给 `media.file_info`**，不要 decode。
- `ttl` 单位秒；示例值 300；`0` = 可长期使用；过期需重新上传（L516, L1400）。
- `raw_url` 有效期与 `ttl` 一致，仅合并路径 + 图片/视频/语音返回。

### 3.5 错误码（上传类，L1422-1431 / L1748-1757 / L1554-1562 / L1628-1637 / L1858-1866 / L1930-1939）

| 错误码 | 描述 | 排查建议（原文） | 出现在哪些端点 |
| --- | --- | --- | --- |
| 850018 | 群被禁言或者机器人被禁言 | 请检查机器人是否被禁言 | 全部 6 个 |
| 850019 | **不支持的文件格式** | 请检查 file_type 是否正确 | 全部 6 个 |
| 850026 | 下载原始文件失败 | 请检查 URL 是否可访问或重试 | 全部 6 个 |
| 850031 | **上传文件超过大小限制** | 请减小文件大小 | 全部 6 个 |
| 850027 | 发送数据超时 | 请稍后重试 | 全部 6 个 |
| 10000 | 不支持的操作 | 请检查请求参数 | 全部 6 个 |
| 40093001 | 文件上传失败，请重试 | 预上传页：申请上传失败/分片转存 BDH 通道异常；files 页：大文件分片上传中 BDH 通道异常 | 全部 6 个 |
| 40093002 | 超过今天发送文件容量上限 | 请明天再试或减少文件大小 | files / part_finish（预上传页未列） |

错误响应统一外壳（L31-48）：`{ "err_code": 40034005, "message": "...", "trace_id": "..." }`，成功时 `err_code=0`；判断失败**看 `err_code` 不看 `message`**。追踪可用响应头 `X-Tps-trace-ID`。

### 3.6 时序与依赖（可直接照抄的伪码）

```
prepare = POST /v2/{users|groups}/{openid}/upload_prepare
          { file_type, file_size, file_name, md5, sha1, md5_10m }
for part in prepare.parts (按 upload_config.concurrency 并发):
    PUT part.presigned_url  body=分片字节
    POST .../upload_part_finish { upload_id, part_index=part.index,
                                  block_size=part.block_size, md5=该片md5 }
file = POST /v2/{users|groups}/{openid}/files
       { file_type, upload_id: prepare.upload_id, file_name, srv_send_msg:false }
POST /v2/{users|groups}/{openid}/messages
     { msg_type:7, media:{ file_info: file.file_info }, msg_id, msg_seq }
```

---

## 4. 明确「规格里未见」的项

1. **base64 / 二进制单请求直传** —— 无 `file_data`、无 base64 字段、无 `content_type` 上传参数（`content_type` 只出现在接收侧 `attachments` 与流式消息的 `content_type`）。唯一单请求方式是 `url`。
2. **单独 merge 端点** —— 无 `merge` 端点，合并 = `/files` + `upload_id`。
3. **分片 PUT 的 Content-Type / 是否需要鉴权头** —— 未写。
4. **分片 PUT 的响应体** —— 未写。
5. **`raw_url` 之外的文件下载/预览接口** —— 未在这批页面出现。
6. **每日发送文件容量上限的具体 MB 数** —— 只有错误码 40093002，无数值。
7. **流式消息能否与 media 组合** —— 未文档化（L2450-2452）。
8. **群聊流式发送端点** —— 不存在（群聊不支持流式参数）。
9. **沙箱/测试环境域名** —— 全文只有 `https://api.bot.qq.com`。
10. **query 参数** —— 11 个端点全部 `NOT DOCUMENTED`。

## 5. 规格自身的矛盾（写代码时要防）

1. **路径参数名 `{user_id}` vs `{user_openid}`**（L2420-2424）：`upload_prepare` / `upload_part_finish` 页面写作 `{user_id}`、`{group_id}`，描述为「用户/群 OpenID」；而 `/files` 与概述页统一用 `{user_openid}` / `{group_openid}`。规格明说「**Unresolved**」。实践建议：这两个端点先用 `{user_openid}` 值填入，若 404/参数错误再试 `{user_id}`（两者都是同一个 openid 值，只是占位名不同——规格未确认，需实测）。
2. `msg_type=3`：概述说发送侧有 0/2/3/7，但别处不可发送 → 与本任务无关，忽略。
3. `file_type` 在 `/files` 请求体中标为「否」却语义上是判别字段（L1367 转录声明）→ 建议始终传。
