# 官机客户端

> 给 **QQ 官方机器人** 用的手机客户端。

QQ 官方机器人只有后端 API、没有可视化前端 —— 它的主人只能在服务器日志里看它说话，本质是个「无头账号」。

官机客户端把这块补上：**在手机上填自己机器人的 AppID + AppSecret 登录，App 自己维持网关长连接收发消息**，界面按 QQ / 微信的心智组织，让机器人像一个正常的 QQ 号那样可聊。

- 包名：`top.aryun.botclient`
- 版本：1.0.6（versionCode 41）
- minSdk 26 / targetSdk 35

---

## 它做什么

| 功能 | 说明 |
|---|---|
| 登录 | 填你自己机器人的 AppID + AppSecret，**凭证只存本机、不上传** |
| 消息 | 文本 / 图片 / 视频 / 语音 / 文件、Ark 卡片、合并转发聊天记录 |
| 会话 | 会话列表、全局搜索、置顶、免打扰、未读与桌面角标 |
| 联系人 | 与「会话」解耦的联系人页，按拼音分组、可收起 |
| 引用 | 左滑引用任意消息；引用条可点击跳回被引用那条 |
| 消息操作 | 长按菜单、撤回打标、复制原文 |
| 群管理 | 禁言 / 解除禁言 / 移出群聊、群成员列表（需平台权限，见下） |
| 本地存储 | 消息、会话、联系人全部落 Room，断线不丢 |

## 关键取舍

**手机当主机，零服务器。** 机器人凭证只在手机本地，没有任何中转。项目作者不提供、也不打算提供服务器托管。

**不引第三方大件。** 没有 DI 框架、没有图片加载库（自写了 `RemoteImage`，OkHttp 读流 → BitmapFactory 采样 → LruCache）、没有 ExoPlayer（`MediaMetadataRetriever` 抽首帧 + `VideoView`）。依赖只有 Compose BOM、Room、OkHttp 和一个 MiuiX 组件库。

## 构建

```bash
# 环境：JDK 17、Android SDK 35、Gradle 8.11.1
export JAVA_HOME=/path/to/jdk-17
export ANDROID_HOME=/path/to/android-sdk
./gradlew :app:assembleStandardRelease
```

产物在 `app/build/outputs/apk/standard/release/`。

> ⚠️ 工作区路径**不能含非 ASCII 字符**，AGP 会直接拒绝。若路径含中文，请从纯 ASCII 的目录（junction / symlink）构建，仓库里已开 `android.overridePathCheck=true` 但仍建议避开。

单测（纯 JVM，不联网、不碰真实数据）：

```bash
./gradlew :app:testStandardReleaseUnitTest
```

## 平台限制（这些是 QQ 开放平台的约束，不是客户端的 bug）

- **没有历史消息接口**。断线期间的群消息永久丢失，所以只能在事件到达那一刻落库。
- **被动回复有时限**：群聊 5 分钟 / 5 次，单聊 60 分钟 / 4 次。
- **主动消息受限**：用户可关闭、单聊与群聊各 20 qpm / 1000 条每天。
- **机器人的「自己发的消息」不推送**。所以本 App 里机器人发送的内容由发送回执写入本地。
- **拿不到真实 QQ 号**，只有 `openid` / `member_openid` / `union_openid`，且 `openid` 按机器人隔离。
- **群管理接口（禁言/踢人/群成员列表/群信息）多数挂 `11253`「仅白名单机器人可用」**，个人主体机器人通常拿不到。
- **不能设群管理员、不能改群名、不能发群公告**，全员禁言只读不能写。
- **机器人无法在群里真正 @ 到人**（四种写法实测全部被渲染成纯文本）。

## 免责

- 本项目为**自用 / 旁加载**性质，不上架应用商店，不收费。
- 所有凭证由使用者自行保管，本项目不收集、不上传任何用户数据。
- 使用本项目可能违反 QQ 机器人平台的相关条款，**风险自负**。

## 致谢

接口行为与实现思路参考了朋友的 [frestoy5/QQBot](https://github.com/frestoy5/QQBot)（只参考逻辑，未复制代码）。
