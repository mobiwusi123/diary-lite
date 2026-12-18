# Diary Lite

一个极简的 Android 日记本，**只用坚果云 WebDAV 同步，不需要注册任何账号**。

从「一本日记」(One Diary) 的界面布局与数据结构还原而来：70dp 日期栏 + 圆角卡片的时间线、三栏对齐的排版、同款配色。数据格式与「一本日记」的 `diary.json` 完全兼容，可以互相导入。

- 纯 Kotlin + Jetpack Compose
- 单 Activity，无 ViewModel 样板，无数据库依赖
- 同步走标准 WebDAV（坚果云 / Nextcloud / 自建都行）
- 无登录、无埋点、无网络权限以外的请求

## 为什么会有这个项目

「一本日记」的官方云同步要求登录官方账号，而它的服务端一旦出问题（返回业务码 500），你的日记就拉不回来了 —— 数据明明在云端，却没有任何本地出口。

这个版本把登录环节整个拿掉，账号体系换成坚果云的 WebDAV：你想换服务器就换服务器，想停就停，数据始终是一份你能直接下载的 JSON。

## 功能

- 时间线列表，按日期倒序，左侧日期栏显示「日」与「月/星期」
- 全文搜索（正文 / 地点 / 标签）
- 新建 / 编辑 / 删除（软删除，多端同步时传播）
- 编辑器自动保存草稿（每 2 秒 + 取消时保留，下次打开自动恢复）
- 图片附件：上传到 WebDAV 的 `/diary/` 目录，按 UUID 命名；保存后自动上传，编辑器里带上传状态角标，详情页显示图片同步状态
- 日历视图：点任意一天跳到列表看当天日记
- 统计视图：全部 / 近一年 / 近半年 / 近三月范围筛选
- 深色模式：跟随系统 / 浅色 / 深色
- 背景图：编辑页与详情页整页铺底，卡片半透明可调
- 导出 / 分享：单篇分享复制，合集导出 Markdown / JSON / CSV（可按日期范围），支持系统分享面板
- 卡片底色：15 色预设 + 自定义 RGB
- 手动 + 自动同步（每 60 秒静默一次），带 ETag 乐观锁与「测试连接」
- 导入「一本日记」导出的 `diary.json`（按 uuid 合并，不覆盖较新的本地日记）

## 数据结构

云端 `diary.json`：

```json
{
  "json": "[{\"content\":\"...\",\"createTime\":1700000000000,...}]",
  "catagory": "[]",
  "model": "[]",
  "tag": "[]"
}
```

注意外层是字符串包一个数组，字段名 `catagory` 是原版的拼写错误，这里原样保留以保持兼容。

单条日记字段：

| 字段 | 说明 |
|---|---|
| `content` | 正文（可含 `\n`） |
| `createTime` / `updateTime` | 毫秒时间戳 |
| `images` / `localImages` | `\|` 分隔的云端 URL / 本地路径 |
| `city` / `address` | 定位信息 |
| `temperature` / `weather` | 天气 |
| `color` | 卡片底色 |
| `latitude` / `longitude` | 坐标 |
| `tag` | 标签 |
| `uuid` | 唯一标识，图片文件名就是它 |
| `isDeleted` | 软删除标记 |

图片存在 WebDAV 的 `/diary/<uuid>.jpeg`，拉取时按 UUID 下载到本地 `files/image/`。

## 构建

需要 JDK 17、Android SDK（compileSdk 34）。

```bash
git clone https://github.com/<you>/diary-lite.git
cd diary-lite
echo "sdk.dir=/path/to/android-sdk" > local.properties
./gradlew :app:assembleRelease
```

产物在 `app/build/outputs/apk/release/app-release.apk`。

release 构建默认用 debug 签名，方便直接安装。要正式签名就在 `app/build.gradle.kts` 里换成自己的 `signingConfig`，并把 keystore 放进 `.gitignore`。

## 字体

仓库**不包含**字体文件。三套字体缺省时会自动退回系统字体，编译和运行都不受影响。想要原版观感，把字体放到 `app/src/main/res/font/`，文件名对齐即可：

| 文件名 | 字体 | 用途 |
|---|---|---|
| `alimama_thin.ttf` | 阿里妈妈方圆体 Thin | 中文正文 |
| `helvetica_thin_ex.otf` | Helvetica Neue Thin Extended | 日期大字 |
| `din_medium.otf` | DIN Medium | 数字强调 |

阿里妈妈方圆体免费商用，可从阿里官方获取。另外两款是商业字体，请自行确认授权，不要随仓库分发。

字体检测在 `Fonts.kt` 里通过反射查 `R.font.<name>` 完成 —— 找不到就走 fallback，所以删掉字体不会导致编译失败。

## 同步

设置里填：

- 服务器：`https://dav.jianguoyun.com/dav`（坚果云）
- 账号：你的坚果云邮箱
- 应用密码：坚果云「账户信息 → 安全选项 → 添加应用密码」生成的那个
- 目录：`/dav/diary/`

**不要用登录密码**，坚果云要求第三方应用使用独立的应用密码。

其他服务同理：Nextcloud 用 `https://<host>/remote.php/dav/files/<user>/`，自建 WebDAV 填自己的地址。

同步语义：按 `uuid` 逐条合并，同一条取 `updateTime` 更大的版本；删除用 `isDeleted=true` 的软删除墓碑，多端同步时能传播删除。上传时带 ETag 做乐观锁，云端被其他设备改过（412）会重新拉取合并后再推。

## 隐私

- 所有数据只存在本地 `filesDir/diary.json` 和你自己的 WebDAV 服务器上
- 没有任何第三方服务器、统计 SDK 或崩溃上报
- 唯一的网络请求是发往你自己配置的 WebDAV 地址
- WebDAV 密码用 Android Keystore（AES-GCM）加密后存 SharedPreferences，旧明文自动迁移

## 许可

MIT，见 [LICENSE](LICENSE)。

本项目与「一本日记」/ One Diary 无关联，不包含其任何代码或资源。界面布局的还原是对公开可见 UI 的行为观察，用于个人数据自救。
