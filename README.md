# 养老陪伴智慧虚拟人

一款面向长者及其家人的原生 Android 应用。长者可以通过语音或文字与虚拟人交流，在社区分享生活，或在「悦享生活」里浏览戏曲、音乐和资讯。应用提供字号调节、家人绑定和紧急呼叫入口。

## 主要功能

| 模块 | 功能 |
| --- | --- |
| 首页 | 虚拟人陪伴、语音和文字输入、形象与背景切换 |
| 社区交互 | 浏览和搜索帖子、发布图文或语音、点赞和评论 |
| 悦享生活 | 戏曲、音乐、资讯浏览与收藏 |
| 我的 | 个人资料、家人绑定、字体与音量设置、紧急呼叫入口 |

## 页面效果

下图为 Android 模拟器实拍。社区和个人中心使用内置示例内容及演示账号。

| 新手引导 | 社区交互 | 发布动态 | 我的中心 |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/guide.png" alt="智能陪伴引导页" width="210"> | <img src="docs/screenshots/community.png" alt="社区交互页面" width="210"> | <img src="docs/screenshots/create-post.png" alt="发布动态页面" width="210"> | <img src="docs/screenshots/profile.png" alt="个人中心页面" width="210"> |

## 技术栈

- Java、AndroidX、XML 布局和 Fragment
- OkHttp、Gson 和 Glide
- 讯飞虚拟人 SDK 与 XRTC 本地依赖

## 本地构建

使用 JDK 17、Android SDK Platform 33 和 NDK 25.2.9519653。使用 Android Studio 打开仓库并同步 Gradle，或在配置好 `ANDROID_HOME` 后运行：

```powershell
.\gradlew.bat assembleDefaultProductDebug
```

macOS 和 Linux 可运行 `./gradlew assembleDefaultProductDebug`。调试版 APK 输出到 `build/outputs/apk/defaultProduct/debug/`，安装时请使用支持 `arm64-v8a` 或 `armeabi-v7a` 的设备。

在本机的 `local.properties` 中按需配置服务。登录、社区和内容接口需要可用的业务后端。虚拟人对话还需要讯飞 SDK 服务凭据。

| 配置项 | 用途 |
| --- | --- |
| `care.apiBaseUrl` | 业务 API 根地址，包含 `/api/app` |
| `care.alertWsUrl` | 告警 WebSocket 地址 |
| `care.tutorialVideoUrl` | 视频教程地址 |
| `avatar.appId`、`avatar.apiKey`、`avatar.apiSecret` | 讯飞虚拟人 SDK 凭据 |

`local.properties` 由 Git 忽略。项目默认使用 Android 调试签名。发布版需要在本机配置自己的签名。
