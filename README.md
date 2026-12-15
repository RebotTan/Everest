# Listen Time

[![Android CI](https://github.com/marckuku/listen-time/actions/workflows/android.yml/badge.svg?branch=dev)](https://github.com/marckuku/listen-time/actions/workflows/android.yml)
[![稳定版](https://img.shields.io/github/v/release/marckuku/listen-time?label=stable)](https://github.com/marckuku/listen-time/releases/latest)
[![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DA675)](#下载安装)
[![AGPL-3.0-or-later](https://img.shields.io/badge/license-AGPL--3.0--or--later-5267B0)](LICENSE)

**Listen Time 是一款集听书、音乐和小说阅读于一体的开源 Android 应用。** 采用 Kotlin、Jetpack Compose 和 Material 3 构建，兼容 MusicFree 插件和 Legado 文本书源。

听书时可以对照文稿，点一句就能跳回去重听。读小说时可以从当前章节开始朗读，收起阅读页后继续听。听书、音乐和朗读共用播放控件，轻点迷你播放器即可回到播放页。

[下载稳定版](https://github.com/marckuku/listen-time/releases/latest) · [反馈问题](https://github.com/marckuku/listen-time/issues) · [参与开发](#参与开发)

## 下载安装

发布版 APK 适用于 **Android 8.0（API 26）及以上的 ARM64 设备**。在发布页展开 **Assets**，下载并安装 `.apk` 文件。标有 **Pre-release** 的版本用于体验新功能。

### 第一次使用

| 想做什么 | 从哪里开始 |
| --- | --- |
| 听书 | 打开「听书」浏览推荐、分类和排行。需要登录或切换账号时，前往「我的 → 听书设置」。 |
| 听音乐 | 在「我的 → 音乐设置 → 插件」导入并启用 MusicFree 插件，再回到「音乐」选择来源。 |
| 读小说 | 在「我的 → 读书设置 → 书源」导入并启用文本书源，再到「读书」搜索书名、加入书架。 |
| 朗读小说 | 在阅读页轻点屏幕中央，选择「朗读」。可使用系统语音，也可自行配置网络语音。 |

音乐插件和小说书源需自行导入。可用的搜索、播放、下载和阅读功能取决于所选来源。音乐和阅读无需登录听书账号，也不消耗听时。

## 功能一览

### 听书

- **发现与追更**　按频道、分类和榜单找书，订阅专辑、关注主播，查看更新和评论。
- **播放与续听**　记住上次播放位置，支持进度同步、书签、倍速、定时关闭，以及按专辑设置音量和跳过片头片尾的时长。
- **同步文稿**　查看节目文稿。缺少文稿时，下载离线语音识别包即可在设备上转写，跟随播放高亮当前句，也可以点按句子定位。
- **离线收听**　按集或整张专辑下载，支持断点续传。可管理多个账号、查看听时余额并设置自动领取。

### 音乐

- **插件与来源**　导入、订阅、更新和排序插件。按来源浏览推荐歌单和榜单，搜索单曲、专辑、歌手、歌单和歌词。
- **播放与歌词**　查看滚动歌词和译文，拖动歌词定位播放位置。支持单曲循环、列表循环、随机播放和队列排序。
- **收藏与下载**　管理「我喜欢」、自建歌单和收藏歌单。播放与下载可分别设置默认音质，也能为当前歌曲单独选择音质。

### 小说阅读

- **书架与换源**　跨书源搜索，合并同一本书的结果。书架支持网格和列表视图，可更换封面、查看进度、切换书源。
- **阅读与排版**　自定义纸张、背景图、字号、字重、行距和页边距。支持覆盖、滑动、淡入、滚动和无动画翻页，也可用音量键翻页。
- **朗读与跟读**　选择声音和语速，支持跟随朗读翻页、自动续读下一章，以及读完本章后停止。
- **缓存与导出**　预存后续章节或按范围批量缓存，用替换规则整理正文，将已缓存的章节导出为 EPUB 或 TXT。

### 日常使用

- **启动偏好**　在「我的」选择启动时打开听书、音乐或读书，底部导航随之调整。
- **外观**　支持跟随系统、浅色、深色和纯黑背景，可调整应用字号、自定义主题色或使用壁纸取色。
- **下载与备份**　统一管理听书和音乐下载。可备份设置、词表、书签、收听历史、歌单和下载记录，恢复前可预览内容。

## 参与开发

日常开发在 `dev` 分支进行，正式发布时合并到 `main`。欢迎通过 [Issues](https://github.com/marckuku/listen-time/issues) 报告问题或提出建议。反馈问题时请附上应用版本、Android 版本、复现步骤和预期结果，并隐去截图或日志中的账号信息。

### 本地构建

准备 JDK 25 和 Android SDK Platform 37，使用仓库自带的 Gradle Wrapper 构建调试版。

```bash
git clone --branch dev https://github.com/marckuku/listen-time.git
cd listen-time
./gradlew :app:assembleDebug
```

生成的 APK 位于 `app/build/outputs/apk/debug/app-debug.apk`。Windows 下请使用 `gradlew.bat`。

<details>
<summary>发布签名与插件运行时</summary>

发布签名从本地 `keystore.properties` 或环境变量 `KEYSTORE_FILE`、`STORE_PASSWORD`、`KEY_ALIAS`、`KEY_PASSWORD` 读取。未配置签名时，`./gradlew :app:assembleRelease` 生成未签名的 APK。

插件运行时依赖已打包在 [packages.js](core/plugin/src/main/assets/musicfree/packages.js) 中。常规构建无需安装 Node.js，仅在更新这些依赖时执行以下命令。

```bash
cd tools/plugin-runtime
npm ci
npm run build
```

</details>

### 项目结构

| 模块 | 职责 |
| --- | --- |
| [app](app) · [designsystem](core/designsystem) | 应用入口、页面、导航、主题和共享组件 |
| [model](core/model) · [data](core/data) | 共享数据模型、内容浏览与搜索 |
| [protocol](core/protocol) · [account](core/account) | 听书协议、登录、账号和听时管理 |
| [media](core/media) · [download](core/download) | 播放、队列、进度、历史、书签和下载 |
| [speech](core/speech) | 离线语音识别、文稿与词表 |
| [plugin](core/plugin) · [plugin-runtime](tools/plugin-runtime) | 音乐插件运行环境与依赖打包工具 |
| [book](core/book) · [rhino](core/rhino) | 书源解析、脚本执行、书架、章节缓存与导出 |

### 提交改动

请以 `dev` 为目标分支提交 Pull Request，说明改动内容和验证结果。界面文案需同时提供英文（`values/`）和简体中文（`values-zh/`）资源。提交前运行以下检查。

```bash
./gradlew checkUiText lint assembleDebug
```

## 社区支持

欢迎在 [LINUX DO](https://linux.do/) 交流使用经验、反馈问题或提出建议。

## 许可与致谢

Listen Time 采用 [GNU AGPL v3.0 或更高版本](LICENSE) 开源。感谢为本项目提供基础的开源项目和贡献者。上游项目、移植范围与授权说明见 [NOTICE](NOTICE)，随应用分发的第三方许可可在「我的 → 关于 → 开源许可」中查看。
