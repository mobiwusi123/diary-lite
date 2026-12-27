# 阅记（Diary Lite）项目交接文档

> 最后更新：2026-12-26 · 版本 2.10（versionCode 21）
> 仓库：<https://github.com/mobiwusi123/diary-lite>（public，`main` 分支）
> 本地：`/root/workspace/diary-lite` · 最新提交 `3f39c73`
> 产物：`/sdcard/Download/DSH-Go/diary-v210.apk`（14.7 MB，15,417,475 字节）

---

## 目录

- [1. 一句话说清这是什么](#1-一句话说清这是什么)
- [2. 功能清单](#2-功能清单)
- [3. 目录结构](#3-目录结构)
- [4. 数据存储](#4-数据存储)
- [5. 同步机制](#5-同步机制)
- [6. 构建](#6-构建)
- [7. 仓库与发布](#7-仓库与发布)
- [8. 已知问题 / 待办](#8-已知问题--待办)
- [9. 关键流程](#9-关键流程)
- [10. 验证方式](#10-验证方式)
- [11. 速查](#11-速查)

---

## 1. 一句话说清这是什么

一个**本地优先**的 Android 日记本 + 电子书阅读器。数据完全归用户自己：日记存本地 JSON，
同步只走用户自己的坚果云 WebDAV（或 Nextcloud / 自建），**没有账号体系、没有服务器、没有埋点**。

- 语言 / 技术栈：Kotlin + Jetpack Compose（主界面）+ Java（原生分页阅读器）
- 包名：`com.diary.lite` · 应用名：阅记 · minSdk 24 · targetSdk 33 · compileSdk 34
- 单 Activity，无 ViewModel 样板、无数据库、无 Room、无 Hilt
- 依赖很少：OkHttp、Compose BOM 2024.02、material3、material-icons-extended

### 为什么会有这个项目

「一本日记」的云同步要登录官方账号，服务端一出问题数据就拉不回来。这个项目把登录环节整个拿掉，
账号体系换成坚果云 WebDAV：想换服务器就换服务器，数据始终是一份能直接下载的 JSON。
数据格式与「一本日记」的 `diary.json` 完全兼容，可以互相导入。

---

## 2. 功能清单

### 日记

| 功能 | 说明 |
|---|---|
| 时间线 | 倒序、置顶在前、其余按月分组；左侧日期栏显示「日 / 星期」 |
| 搜索 | 常驻列表上方，正文 / 地点 / 标签 / 城市；命中处高亮 |
| 筛选 | 全部 / 有图 / 有标签 / 置顶 |
| 新建 / 编辑 | 整页编辑器，自动保存草稿（约 1 秒防抖），取消时保留草稿下次恢复 |
| 删除 | 软删除（`isDeleted=true` 墓碑），多端同步时传播 |
| 图片附件 | 长边压到 1600、JPEG 86，存 `filesDir/images/<uuid>.jpeg`，保存后自动上传 |
| 卡片底色 | 15 色预设 + 自定义 RGB（存 `Diary.color`） |
| 背景图 | 编辑页 / 详情页整页铺底，半透明卡片可调，可分别开关（存 `filesDir/bg/`） |
| 置顶 | 复用 `color="#PIN"` 字段（旧版还认 `tag="pin"`） |
| 日历 | 宽屏左右分栏（左月历 / 右当天日记），竖屏上下排 |
| 统计 | 全部 / 近一年 / 近半年 / 近三月；连续天数、记录天数、篇数、字数、图片、每月柱状 |
| 导出 / 分享 | Markdown / JSON / CSV（可按日期范围），可连图片一起分享 |
| 导入 | 「一本日记」的 `diary.json`，按 uuid 合并，不覆盖较新的本地条目 |

### 阅读

| 功能 | 说明 |
|---|---|
| 书架 | 导入 TXT / EPUB，封面网格，显示进度；书籍 + 进度随 WebDAV 同步 |
| 原生阅读器 | 分页翻页 / 连续滚动两种模式、目录、书签、进度、字号边距行距、四种底色、自动翻页 |
| 划线与笔记 | 选中文字 → 浮动操作条（划线 / 写笔记）；**划线是文字下方的下划线，不是色块** |
| 日记阅读页 | 选中的日记可以进阅读页，同样能划线、写笔记 |
| 阅读想法 | 写想法存成一条本地日记（tag=`阅读想法`），不走云端 |
| 标注汇总 | 按来源分组（每本书一组 + 日记一组），可只看带笔记的 |
| 阅读笔记 | 书本里写的笔记可以存成日记 |

### 外观 / 系统

- 主题：跟随系统 / 浅色 / 深色；5 套强调色（青瓷 / 靛蓝 / 松绿 / 琥珀 / 玫瑰）
- 宽屏（≥840dp）：左侧导航栏 + 列表详情双栏；手机竖屏：底部四个 tab
- 同步：手动 + 每 60 秒静默；带 ETag 乐观锁；有「测试连接」
- 设置：整页四组（同步 / 外观 / 导入备份 / 关于）
- 版本号：`2.10`（versionCode 21）

---

## 3. 目录结构

```
diary-lite/
├── app/src/main/java/
│   ├── com/diary/lite/          ← Compose 界面 + 数据层（32 个 .kt，约 8900 行）
│   └── com/modu/wereadlite/     ← 原生分页阅读器（Java，约 10350 行）
├── app/src/main/res/            ← 图标、三套字体、values
├── app/build.gradle.kts
├── build.gradle.kts / settings.gradle.kts / gradle.properties
├── gradlew / gradle/wrapper/
├── README.md                    ← 面向用户的功能与构建说明
└── HANDOFF.md                   ← 本文件
```

### 3.1 Kotlin 文件一览（`com/diary/lite/`）

**设计系统 / 基础**

| 文件 | 作用 |
|---|---|
| `Theme.kt` | 主题模式、强调色、`Palette`、`DiaryTheme`、`ThemePrefs`（含 deviceName） |
| `Ui.kt` | 设计 token `Dim` 与通用组件：`AppCard` / `Pill` / `Segmented` / `SectionHeader` / `EmptyState` / `SearchField` / `SettingRow` / `SwitchRow` / `ConfirmDialog` / `MessageHost` / `AppField` / `PrimaryButton` / `GhostButton` / `PageBar` / `BigNumber` |
| `Dates.kt` | 日期格式化、相对日期、列表分组 `groupForTimeline()`、搜索匹配、`excerpt()` |
| `Fonts.kt` | 三套字体的反射加载；可变字体按字重分 4 档 |

**数据层**

| 文件 | 作用 |
|---|---|
| `Diary.kt` | 日记数据模型（与一本日记 `diary.json` 字段兼容） |
| `DiaryStore.kt` | 读写 `filesDir/diary.json`；`addThoughtFromReader()` 供 Java 阅读器调用 |
| `Annotation.kt` | 标注模型 + 区间工具（`Annotations`：重叠 / 锚点校验 / 编辑后平移 / 合并） |
| `AnnotationStore.kt` | 读写 `filesDir/annotations.json`，含 `deleted` 墓碑（格式 version 1，旧版兼容） |
| `Book.kt` | 书籍模型、`BookChapter`、`BookFormat` |
| `BookStore.kt` | 导入 TXT / EPUB、章节拆分、进度、导出 / 导入压缩包、云端合并 |
| `BookBookmarks.kt` | 书签模型 `BookBookmark` + `BookmarkStore`（`filesDir/book_bookmarks.json`） |
| `ImageStore.kt` | 图片导入压缩、本地缓存路径、删除 |
| `Merge.kt` | 多端合并：按 uuid 取 updateTime 最大者，保留软删除墓碑 |
| `Share.kt` | 单篇 / 合集格式化、系统分享、导入合并 |
| `CryptoPrefs.kt` | WebDAV 密码 AES-GCM 加密存 SharedPreferences（Keystore 不可导出） |
| `Bg.kt` | 背景图导入 / 透明度 / 开关 |
| `WebDavSync.kt` | WebDAV 全部网络操作：日记、图片、书籍、阅读标注 |

**状态 / 同步**

| 文件 | 作用 |
|---|---|
| `AppState.kt` | 应用状态持有者：读写日记、置顶、删除、改色、同步、导入；带 ETag 的推送重试只此一处 |
| `ReadingMarks.kt` | 阅读标注的统一读写与合并：`annotations.json` + `wereadlite` 里的书本划线 / 书签，含墓碑 |
| `MarkSync.kt` | 阅读标注同步到云端 `reading-marks.json`；`@JvmStatic` 供 Java 阅读器调用 |

**界面**

| 文件 | 作用 |
|---|---|
| `MainActivity.kt` | 入口 + 导航骨架：四个 tab、宽屏侧栏、双栏、生命周期回调 |
| `TimelineScreen.kt` | 时间线、搜索、筛选、日记卡片、缩略图、关键词高亮 |
| `DetailScreen.kt` | 日记详情、图片区、上云状态、单图预览 |
| `EditorScreen.kt` | 编辑器、草稿 `DraftStore`、背景图 `BgDialog`、底色 `CardColorDialog` |
| `InsightsScreen.kt` | 日历 `CalendarPane` + 统计 `StatsPane` |
| `SettingsScreen.kt` | 设置整页 + 导出对话框 `ExportDialog` |
| `BookShelfScreen.kt` | 书架网格 + 删除确认 |
| `ReaderScreen.kt` | 日记阅读页：划线、写笔记、笔记弹层、换一篇 |
| `ReadingNotesScreen.kt` | 阅读标注汇总（书本划线 + 日记划线，分组展示） |
| `BookReaderScreen.kt` | **旧版 Compose 书籍阅读页（约 1285 行，已不接线，见 §8）** |
| `NativeBookReaderActivity.kt` | 跳板：把阅记书架进度灌进 `wereadlite` 偏好，再启动 Java `ReaderActivity` |
| `BookPager.kt` | 分页计算工具（只被 `BookReaderScreen` 使用，同样不接线） |

### 3.2 Java 阅读器（`com/modu/wereadlite/`）

| 文件 | 作用 |
|---|---|
| `ReaderActivity.java`（约 3200 行） | 阅读页本体：菜单、目录、书签、进度、字体面板、划线、写想法 |
| `PageView.java`（约 1120 行） | 正文视图：分页 / 连续滚动、选区把手、划线绘制（`UnderlineSpan`）、高亮命中 |
| `Highlights.java` | 书本划线数据层（JSON 编解码、增删、去重、排序） |
| `Bookmarks.java` | 书签数据层（与 `Highlights` 同构） |
| `LocalBooks.java` | 本地书目录 / 章节读取；`isLocal()` 恒为 true（阅记只走本地书） |
| `Store.java` | `SharedPreferences("wereadlite")` 封装：`hl_` / `bm_` / `lp_` / `rd_` 等 |
| `Ui.java` | 墨水屏灰阶配色与控件工厂（`applyNight`） |
| `Api.java` / `Eink.java` / `Sync.java` / `Protocol.java` / `Resume.java` / `Progress.java` / `Pager.java` / `SeekRow.java` / `Covers.java` / `NavIcon.java` / `Backup.java` / `Demo.java` / `Detent.java` / `Trace.java` / `Json.java` / `Tls.java` | 微信读书接口、同步、进度、UI 工具等（历史遗留，本地书模式下多数不参与主流程） |

---

## 4. 数据存储

### 4.1 本地（`/data/data/com.diary.lite/`）

| 路径 | 内容 | 格式 |
|---|---|---|
| `files/diary.json` | 日记（含软删除条目） | `{"json":"[...]","catagory":"[]","model":"[]","tag":"[]"}` |
| `files/annotations.json` | 日记划线 / 笔记 + 墓碑 | `{"annotations":"[...]","deleted":{id:ts},"version":1}` |
| `files/books.json` | 书架目录 + 删除墓碑 | `{"version":2,"books":[...],"deletedBooks":{id:ts}}` |
| `files/books/<bookId>-chapter-<n>.txt` | 章节正文 | UTF-8 纯文本 |
| `files/books/<bookId>.epub/.txt` | 原始文件 | 二进制 |
| `files/book_bookmarks.json` | 阅记侧书签（Compose 阅读页用） | `{"bookmarks":"[...]","version":1}` |
| `files/images/<uuid>.jpeg` | 日记图片缓存 | JPEG |
| `files/bg/<uuid>.jpeg` | 背景图 | JPEG |
| `files/draft.json` | 编辑器草稿 | `{initialId,content,tag,images,ts}` |
| `shared_prefs/wereadlite.xml` | 原生阅读器偏好：`hl_<bookId>` 书本划线、`bm_<bookId>` 书签、`dl_` / `db_` 墓碑、`lp_` 阅读位置、`rd_` 阅读时长 | XML |
| `shared_prefs/webdav.xml` | 服务器、账号、加密后的应用密码 | XML |
| `shared_prefs/theme.xml` | 主题模式 + 强调色 | XML |
| `shared_prefs/bg.xml` | 背景图元数据 | XML |
| `shared_prefs/pinned.xml` | 旧版置顶（已迁移到 `Diary.color`，读完即清） | XML |

### 4.2 云端（WebDAV，目录 `/diary/`）

| 路径 | 内容 |
|---|---|
| `diary.json` | 日记全集（带 ETag 乐观锁） |
| `<uuid>.jpeg` | 日记图片 |
| `reading-marks.json` | 阅读标注快照（日记划线 + 书本划线 + 书签 + 墓碑） |
| `books/index.json` | 书架目录 + 删除墓碑 |
| `books/<bookId>.zip` | 单本书压缩包（manifest + 原文件 + 章节文本） |

### 4.3 关键数据格式

**日记单条**（`Diary.kt`）：`content`、`createTime` / `updateTime`（毫秒）、`images` / `localImages`（`|` 分隔）、
`city` / `address`、`temperature` / `weather`、`color`、`latitude` / `longitude`、`device`、`tag`、`uuid`、`isDeleted`、`recordTime`（兼容字段）。

**置顶**：`color == "#PIN"`（旧版还认 `tag == "pin"`）。

**标注**（`Annotation.kt`）：`id`、`diaryUuid`（日记 uuid，或 `book:<bookId>:chapter:<n>`）、`start` / `end`（字符下标，含头不含尾）、
`quote`（原文快照）、`note`、`color`、`createTime` / `updateTime`。

**书本划线**（`hl_<bookId>`，JSON 数组）：`{"u":章节uid,"i":章节下标,"s":起点,"e":终点,"x":摘录,"r":云端id,"g":range,"t":时间}`。

**书签**（`bm_<bookId>`）：`{"u":章节uid,"c":章节名,"i":章节下标,"o":章内偏移,"e":摘录,"t":时间}`。

**阅读标注快照**（`reading-marks.json` / `ReadingMarks.localSnapshot`）：
```json
{
  "version": 1,
  "annotations": [ /* Annotation 对象 */ ],
  "deletedAnnotations": { "<id>": 1700000000000 },
  "books": {
    "<bookId>": {
      "highlights": [ /* hl 条目 */ ],
      "bookmarks": [ /* bm 条目 */ ],
      "deletedHighlights": [ /* 墓碑条目，带 t */ ],
      "deletedBookmarks": [ /* 墓碑条目，带 t */ ]
    }
  },
  "updatedAt": 1700000000000
}
```

---

## 5. 同步机制

### 5.1 总览

| 数据 | 方向 | 冲突策略 |
|---|---|---|
| 日记 | 双向 | 按 uuid 取 `updateTime` 最大者；删除用 `isDeleted` 墓碑 |
| 图片 | 上传为主 | 本地有、云端无就传；按 UUID 命名 |
| 书籍 | 双向 | 书架目录带 ETag 乐观锁；进度取 `progressUpdatedAt` 较新者；删除用 `deletedBooks` 墓碑 |
| 阅读标注 | 双向 | 日记划线按 `id` + `updateTime`；书本划线 / 书签按 `(u,i,s,e)` / `(u,i,o)` + 时间；删除用墓碑 |

### 5.2 触发时机

1. **手动**：时间线顶栏同步按钮 / 侧栏同步按钮 / 设置页
2. **自动**：进应用时一次、每 60 秒静默一次（`MainActivity` 的 `LaunchedEffect`）
3. **写操作后**：保存 / 删除 / 置顶 / 改色 → 立刻推一次（失败只提示，不打断）
4. **阅读标注**：原生阅读器划线、删线、书签增删后 `MarkSync.kick(this)` 后台推；回到应用 `ON_RESUME` 时刷新并推一次

### 5.3 乐观锁

- 日记、书架目录、阅读标注都带 `ETag` 条件写（`If-Match`）
- 412 冲突 → 重新拉取 → 合并 → 再推（`AppState.pushWithRetry` / `WebDavSync.syncBooks` / `MarkSync.sync`）

### 5.4 同步的边界（**重要，接手先看**）

- **整份覆盖式同步**：`diary.json` 是一次读写整个数组；两台设备同时改不同日记时，靠 `Merge` 取较新版本，不会合并同一条的字段级改动
- **`annotations.json` 的墓碑只在新格式里**：旧版 App 读不了 `deleted` 字段但也不会报错（`optJSONObject` 为空）
- **`wereadlite` 的 `hl_` / `bm_` 不在 `annotations.json` 里**，而是通过 `ReadingMarks` 汇总进 `reading-marks.json`；`MarkSync` 会过滤掉书架里不存在的书
- **书籍压缩包按 bookId 命名**，云端 `books/index.json` 记录目录 + 删除墓碑

---

## 6. 构建

### 6.1 本机（这台平板）的固定做法

```bash
cd /root/workspace/diary-lite
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-arm64
./gradlew --offline :app:assembleRelease -Dorg.gradle.jvmargs="-Xmx1600m"
```

- **必须用 JDK 17**：JDK 21 缺 `jlink`，release 构建会在 `compileReleaseJavaWithJavac` 报
  `jlink executable .../bin/jlink does not exist`
- **必须 `--offline`**：这台机器联网慢，依赖都在 `~/.gradle/caches`
- **aapt2 覆盖**：`~/.gradle/gradle.properties` 里有 `android.aapt2FromMavenOverride=/usr/bin/aapt2`（x86 桩 + 原生二进制手工拼装）
- 产物：`app/build/outputs/apk/release/app-release.apk`（约 14.7 MB）
- 构建一次约 2.5–5 分钟；内存紧，别同时跑别的重进程

### 6.2 一般机器

```bash
echo "sdk.dir=/path/to/android-sdk" > local.properties
./gradlew :app:assembleRelease
```

需要 JDK 17、Android SDK（compileSdk 34）。release 默认用 **debug 签名**，方便直接装。
要正式签名就在 `app/build.gradle.kts` 里换 `signingConfig`，keystore 放进 `.gitignore`。

### 6.3 安装到平板

```bash
# 1. 拷到 /data/local/tmp（/sdcard 上 system_server 读不到，会报 avc denied）
cp /sdcard/Download/DSH-Go/diary-v210.apk /data/local/tmp/diary-v210.apk
# 2. 用 cmd package install（pm install 在这台机器上会 invalidArguments）
cmd package install -r /data/local/tmp/diary-v210.apk
```

**签名必须和已装版本一致**（debug keystore，SHA-256 `2d:b9:eb:...:7f:f0`），否则覆盖安装失败。

### 6.4 版本号

改 `app/build.gradle.kts` 的 `versionCode` / `versionName`，以及 `MainActivity.kt` 里传给 `SettingsScreen` 的 `versionName`。
当前：`versionCode 21` / `versionName "2.10"`。

---

## 7. 仓库与发布

- 仓库：<https://github.com/mobiwusi123/diary-lite>（public，`main`）
- 推送凭据已存在 `~/.git-credentials`（权限 600），全局 `credential.helper=store`
- 直接 `git push origin main` 即可；**不要把 token 写进仓库或 `.git/config`**
- token 失效时：GitHub → Settings → Developer settings → Personal access tokens 重新生成，更新 `~/.git-credentials`

### 最近的提交

```
3f39c73 fix: 标注同步只保留书架里存在的书，并清理本地孤立 key
b61662c feat: 阅读标注接入云端同步（v2.10）
2f7e86a feat: 划线从色块改成文字下方的下划线
76b9255 fix: 日历页竖屏改成上下布局
25e4431 docs: README 补上阅读功能、代码结构与构建说明
b78f693 refactor: 界面与交互重做（v2.9）
```

### v2.9 重构要点（2026-12-26）

- 把 1850 行的 `MainActivity` 拆成 `AppState` + 六个界面文件；同步重试逻辑从 5 处收敛到 1 处
- 建立设计系统 `Theme.kt` + `Ui.kt`；5 套强调色；字体按字重分 4 档（原来全挂在 Thin 上）
- 导航：底部四 tab + 宽屏侧栏 / 双栏
- 时间线常驻搜索框 + 筛选；详情页删除入口只留一个；日历本页出当天日记；统计放大字号；设置改整页；书架改封面网格；标注按来源分组

---

## 8. 已知问题 / 待办（接手先看）

### 8.1 死代码（不影响运行，但别被误导）

- **`BookReaderScreen.kt`**（1285 行）：旧版 Compose 书籍阅读页，**已不接线**。书架点开书走的是
  `NativeBookReaderActivity` → `com.modu.wereadlite.ReaderActivity`。`BookPager.kt` 只被它用。
- `com/modu/wereadlite/` 里的一批类（`Api` / `Eink` / `Sync` / `Protocol` / `Resume` / `Covers` / `Demo` 等）是历史遗留的微信读书接口代码，
  本地书模式下多数不参与主流程，但 `ReaderActivity` 仍引用其中一些
- `SettingsScreen` 的「导入 / 导出」里 `Import diary.json` 走 `AppState.importJson`，`ReadingMarks` 的导入导出覆盖两类标注

### 8.2 功能上的已知限制

1. **同步是整份覆盖**：多设备同时改不同日记靠 `updateTime` 取新，同一条的字段级改动不合并
2. **图片上传依赖保存后自动推**：弱网下可能漏传，详情页有「立即上传」按钮
3. **书签有两套**：Compose 阅读页的 `book_bookmarks.json` 与原生阅读器的 `bm_<bookId>` 不互通
4. **`annotations.json` 的墓碑**只在本机与 `reading-marks.json` 之间传播；导出的裸数组格式不含墓碑
5. **统计页的「连续记录」**按自然日算，当天没写就从昨天往前数

### 8.3 踩过的坑（别重复）

- **JDK 21 编不了 release**（缺 jlink）→ 用 `JAVA_HOME=/usr/lib/jvm/java-17-openjdk-arm64`
- **`pm install` 在这台机器上会 `invalidArguments`** → 用 `cmd package install -r`，且 APK 要先拷到 `/data/local/tmp/`
- **`/sdcard` 上的文件 system_server 读不到**（avc denied）→ 必须先 `cp` 到 `/data/local/tmp/`
- **`dumpsys`/`logcat` 里 `ULD` 调试日志**：曾经在 `PageView` 里加过临时 `Log.i("ULD", ...)` 排查划线不显示，
  现在已删除；排查类似问题可临时加，但记得清掉
- **`PageView` 的划线**最终用 `UnderlineSpan`（系统下划线）而不是自绘 `drawLine`：
  自绘版本在滚动模式下坐标没对齐，实测看不到线；`UnderlineSpan` 走的是原来 `BackgroundColorSpan` 那条已验证的 span 通道
- **构建被打断**（harness 重启）时，重新跑一次 `assembleRelease` 即可，Gradle 增量会接着做

---

## 9. 关键流程（改代码前先看）

### 9.1 保存一篇日记

`EditorScreen.save()` → 组装 `Diary` → `AppState.save(d, imagesChanged, oldContent)`：
1. IO 线程：`annotationStore.onContentEdited(...)` 平移划线锚点
2. 写 `diary.json`
3. `refresh()` 刷新状态
4. 有账号时：`dav.ensureDir()` → `uploadMissing` → `pushWithRetry`（带 ETag）

### 9.2 阅读器划线

`ReaderActivity.createHighlight()` → `Highlights.add` → `persistMarks()` 写 `hl_<bookId>` →
`MarkSync.kick(this)`（后台线程）→ `MarkSync.sync()`：
1. `ReadingMarks.localSnapshot()` 汇总本地
2. `dav.pullReadingMarks()` 拉云端
3. `ReadingMarks.merge()` 合并
4. `dav.pushReadingMarks(merged, etag)`，412 就重拉合并再推
5. 过滤掉书架里不存在的书
6. `ReadingMarks.applySnapshot()` 写回本地

### 9.3 从阅读器回到应用

`MainActivity` 的 `DisposableEffect(lifecycleOwner)` 监听 `ON_RESUME` → `state.bumpAnnotations()` + `state.syncMarksQuiet()`

### 9.4 书签删除

原生阅读器三条删除路径（notes 面板 / 目录内联 / 书签列表）都会：
`ReadingMarks.removeBookmark(...)`（写 `db_` 墓碑）→ `MarkSync.kick(...)`

---

## 10. 验证方式

### 10.1 编译

```bash
export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-arm64
./gradlew --offline :app:assembleRelease
```

### 10.2 装机 + 冒烟

```bash
cp /sdcard/Download/DSH-Go/diary-v210.apk /data/local/tmp/diary-v210.apk
cmd package install -r /data/local/tmp/diary-v210.apk
am force-stop com.diary.lite; logcat -c
am start -n com.diary.lite/.MainActivity
```

- 看 `logcat | grep -E "MarkSync|FATAL"`：应出现 `标注已同步: 日记划线=N 书本划线=M`，无 FATAL
- 界面走查：时间线 / 搜索 / 筛选 / 详情 / 编辑 / 日历（横竖屏）/ 统计 / 书架 / 标注 / 设置

### 10.3 数据无损核对

升级前先备份 `/data/data/com.diary.lite`，升级后对比 `diary.json`：
条数一致、uuid 零丢失、内容零变化、外层字段仍是 `catagory` / `json` / `model` / `tag`。

### 10.4 截图分析（没有图像能力时的替代）

用 `screencap -p` 截图后用 Python/PIL 分析像素：文字行高、横线厚度、颜色分布。
例如验证下划线：找文字行下方 3px 厚的长横段。

---

## 11. 速查

| 想做什么 | 看哪个文件 |
|---|---|
| 改配色 / 主题 | `Theme.kt` |
| 加通用组件 | `Ui.kt` |
| 改日记字段 / 兼容性 | `Diary.kt` + `DiaryStore.kt` |
| 改同步逻辑 | `WebDavSync.kt` + `AppState.kt` |
| 改标注同步 | `ReadingMarks.kt` + `MarkSync.kt` |
| 改时间线 | `TimelineScreen.kt` |
| 改阅读器 | `com/modu/wereadlite/ReaderActivity.java` + `PageView.java` |
| 改设置 | `SettingsScreen.kt` |
| 改构建 | `app/build.gradle.kts` + `gradle.properties` |

### 联系 / 归属

- 作者：mobiwusi123（GitHub）
- 数据格式兼容「一本日记」，但与官方无关联，不含其代码或资源
- 许可：MIT（见 `LICENSE`）
