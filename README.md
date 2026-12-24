# Listen Time

[![Android CI](https://github.com/marckuku/listen-time/actions/workflows/android.yml/badge.svg?branch=dev)](https://github.com/marckuku/listen-time/actions/workflows/android.yml)
[![稳定版](https://img.shields.io/github/v/release/marckuku/listen-time?label=stable)](https://github.com/marckuku/listen-time/releases/latest)
[![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3DA675)](#下载安装)
[![AGPL-3.0-or-later](https://img.shields.io/badge/license-AGPL--3.0--or--later-5267B0)](LICENSE)

**Listen Time 是一款专注有声听书体验的开源 Android 应用。** 采用 Kotlin、Jetpack Compose 和 Material 3 Expressive 构建。

听书时可以对照官方文稿或离线语音转写文稿，点一句就能跳回去重听；也支持专辑词表与可选的智能服务润色，提升专有名词与人名识别准确度。

[下载稳定版](https://github.com/marckuku/listen-time/releases/latest) · [反馈问题](https://github.com/marckuku/listen-time/issues) · [参与开发](#参与开发)

## 下载安装

发布版 APK 适用于 **Android 8.0（API 26）及以上的 ARM64 设备**。在发布页展开 **Assets**，下载并安装 `.apk` 文件。标有 **Pre-release** 的版本用于体验新功能。

### 第一次使用

打开「听书」浏览推荐、分类、频道和榜单，或通过搜索查找专辑、节目与主播。需要登录、切换账号或管理听时余额时，前往「我的 → 听书设置」。

## 功能一览

### 听书与发现

- **发现与追更**　按频道、分类和榜单找书，订阅专辑、关注主播，查看更新和评论。
- **播放与续听**　记住上次播放位置，支持进度同步、书签、倍速、定时关闭，以及按专辑设置音量和跳过片头片尾的时长。
- **同步文稿与离线转写**　查看官方节目文稿；缺少文稿时，下载离线语音识别包（sherpa-onnx）即可在本地转写，跟随播放高亮当前句，也可以点按句子定位。
- **词表与智能服务**　按专辑维护人名/专有名词词表（支持拼音模糊纠错、主角加权、别名与代词纠正）；可自配 OpenAI 兼容或 Anthropic 接口进行文稿润色与简介词表提取。
- **离线收听与账号**　按集、按集数范围或整张专辑下载，支持断点续传。可管理多个账号、查看听时余额并设置自动领取。

### 日常使用

- **外观**　支持跟随系统、浅色、深色和纯黑背景，可调整应用字号、自定义主题色或使用壁纸取色，并适配平板侧边导航与双栏布局。
- **下载与备份**　统一管理听书离线下载。可备份设置、专辑词表、书签、收听历史、下载记录及（可选）账号登录信息，恢复前可预览内容。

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
<summary>发布签名</summary>

发布签名从本地 `keystore.properties` 或环境变量 `KEYSTORE_FILE`、`STORE_PASSWORD`、`KEY_ALIAS`、`KEY_PASSWORD` 读取。未配置签名时，`./gradlew :app:assembleRelease` 生成未签名的 APK。

</details>

### 项目结构

| 模块 | 职责 |
| --- | --- |
| [app](app) · [designsystem](core/designsystem) | 应用入口、页面、导航、主题和共享组件 |
| [model](core/model) · [data](core/data) | 共享数据模型、内容浏览与搜索 |
| [protocol](core/protocol) · [account](core/account) | 听书协议、登录、账号和听时管理 |
| [media](core/media) · [download](core/download) | 播放、队列、进度、历史、书签和离线下载 |
| [speech](core/speech) · [ai](core/ai) | 离线语音识别、文稿、词表与智能服务 |

### 提交改动

请以 `dev` 为目标分支提交 Pull Request，说明改动内容和验证结果。界面文案需同时提供英文（`values/`）和简体中文（`values-zh/`）资源。提交前运行以下检查。

```bash
./gradlew checkUiText lint assembleDebug
```

## 社区支持

欢迎在 [LINUX DO](https://linux.do/) 交流使用经验、反馈问题或提出建议。

## 许可与致谢

Listen Time 采用 [GNU AGPL v3.0 或更高版本](LICENSE) 开源。感谢为本项目提供基础的开源项目和贡献者。上游项目、移植范围与授权说明见 [NOTICE](NOTICE)，随应用分发的第三方许可可在「我的 → 关于 → 开源许可」中查看。
