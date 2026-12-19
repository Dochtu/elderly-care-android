# 养老陪伴智慧虚拟人（Elderly Care Android）

面向老年群体情感陪伴与安全监护场景的原生 Android 应用（中国程序设计大赛 **国家三等奖** 获奖作品），集 **虚拟人实时语音/文字互动**、**长者互动社区**、**悦享生活（戏曲/音乐/资讯）** 与 **多传感器跌倒监护告警** 于一体。

赛后针对原工程巨型页面耦合、首屏全量串行请求卡顿、音视频异步回调竞态及内存泄漏风险，主导完成了 **Java / Kotlin 混编与 Jetpack 渐进式 MVVM 架构重构**。

---

## 页面预览

下图为 Android 实机/模拟器运行截图（社区支持 Room 离线缓存与内置演示种子数据）：

| 智能陪伴引导 | 社区交互（MVVM 重构） | 发布图文/语音动态 | 个人与监护中心 |
| :---: | :---: | :---: | :---: |
| <img src="docs/screenshots/guide.png" alt="智能陪伴引导页" width="205"> | <img src="docs/screenshots/community.png" alt="社区交互页面" width="205"> | <img src="docs/screenshots/create-post.png" alt="发布动态页面" width="205"> | <img src="docs/screenshots/profile.png" alt="个人中心页面" width="205"> |

---

## 整体架构设计

项目采用 **Java / Kotlin 混编渐进式架构**：存量稳定模块保留 Java 实现并补齐生命周期与泄漏治理，高频迭代与复杂状态模块使用 Kotlin + Coroutines / Flow + Jetpack 组件按 **MVVM + Repository + 单向数据流（UDF）** 分层演进。

```mermaid
flowchart TB
    subgraph UI["UI 视图层 (Activity / Fragment / ViewBinding)"]
        Splash["SplashActivity<br/>隐私合规门禁 + AtomicBoolean 时序锁"]
        Main["MainContainerActivity<br/>hide/show + setMaxLifecycle + 重建防重叠"]
        CommunityUI["FeaturesFragment.kt (&lt;300 行)<br/>ListAdapter + DiffUtil + repeatOnLifecycle"]
        AvatarUI["HomeFragment.java<br/>虚拟人渲染容器与交互面板"]
    end

    subgraph State["状态管理与控制器层"]
        VM["CommunityViewModel.kt<br/>viewModelScope + StateFlow + Channel"]
        AvatarCtrl["AvatarSessionController.kt<br/>sealed interface AvatarSessionState 状态机"]
    end

    subgraph Data["数据仓库与基础服务层"]
        Repo["CommunityRepository.kt<br/>Hilt DI + 分页加载 + 评论按需懒加载"]
        RoomDB[("Room: CareDatabase / PostDao<br/>SSOT 单一数据源离线秒开")]
        Net["Retrofit + OkHttp<br/>AuthInterceptor + TimingInterceptor"]
        SDK["讯飞 Avatar SDK / XRTC<br/>16kHz 单声道 16-bit PCM + 硬件 AEC"]
        FallSvc["FallDetectionService 前台服务<br/>加速度计 + 陀螺仪 + 计步器 + 10s 定位告警"]
    end

    Splash --> Main
    Main --> CommunityUI
    Main --> AvatarUI
    CommunityUI --> VM
    VM --> Repo
    Repo --> RoomDB
    Repo --> Net
    AvatarUI --> AvatarCtrl
    AvatarCtrl --> SDK
    Splash -.隐私授权通过后拉起.-> FallSvc
```

---

## 核心技术攻关与源码导航

为便于代码审阅，以下按核心技术模块列出重构前痛点、治理方案及对应源码入口：

### 1. 渐进式 MVVM 重构与单向数据流（UDF）治理
- **重构痛点**：原社区页 `FeaturesFragment` 超过 2000 行，网络请求、JSON 解析、多媒体播放、弹窗与适配器全部耦合在同一视图类中。
- **治理方案**：采用 **Java/Kotlin 混编** 与 **Hilt 统一依赖注入（`@HiltAndroidApp` / `@AndroidEntryPoint` / `@HiltViewModel` / `CommunityModule`）**，拆分为 `Fragment` → `ViewModel` → `Repository` 三层；利用 `viewModelScope`、`StateFlow` 与 `repeatOnLifecycle(Lifecycle.State.RESUMED)`（配合宿主 `setMaxLifecycle(STARTED/RESUMED)` 在 Tab 隐藏时暂停收集）构建单向数据流，配合 `Channel` 发送 Toast / 弹窗等一次性副作用事件；启用 `ViewBinding` 并在 `onDestroyView()` 置空，将视图层代码缩减至 **300 行以内**。
- **源码入口**：
  - 视图层：[FeaturesFragment.kt](src/main/java/com/virhuman/testsdk/fragments/FeaturesFragment.kt)
  - 状态与事件契约：[CommunityContract.kt](src/main/java/com/virhuman/testsdk/community/ui/CommunityContract.kt)
  - ViewModel（`@HiltViewModel`）：[CommunityViewModel.kt](src/main/java/com/virhuman/testsdk/community/ui/CommunityViewModel.kt)
  - Hilt 依赖注入模块：[CommunityModule.kt](src/main/java/com/virhuman/testsdk/community/di/CommunityModule.kt)

### 2. 实时音视频链路与显式状态机治理
- **重构痛点**：讯飞 Avatar SDK / XRTC 推拉流、首帧渲染、麦克风录音与异常重连跨越多个异步回调线程，原先通过 8 个分散的 `volatile boolean` 标志位拼接判断，极易产生状态竞态。
- **治理方案**：抽离 `AvatarSessionController`，使用 Kotlin `sealed interface AvatarSessionState`（`Idle` / `Unconfigured` / `InitializingSdk` / `ConnectingStream` / `Ready` / `Recording` / `Speaking` / `Retrying` / `Error`）建模互斥状态；配置 **16 kHz 单声道 16-bit PCM** 音频采集，并将 `AudioRecorder.audioSessionId` 注入流播放器协同底层硬件回声消除（AEC）；实现 **首帧 60s Watchdog**、**ASR / NLP 主线程回显** 及针对 `700003` / `700004` / `11203` / `10170` 错误码的 **有限退避重试（最多 3 次）**。
- **源码入口**：
  - 显式状态机与重试策略：[AvatarSessionState.kt](src/main/java/com/virhuman/testsdk/avatar/AvatarSessionState.kt)
  - 音视频会话控制器：[AvatarSessionController.kt](src/main/java/com/virhuman/testsdk/avatar/AvatarSessionController.kt)
  - 首页交互宿主（Java/Kotlin 混编调用）：[HomeFragment.java](src/main/java/com/virhuman/testsdk/fragments/HomeFragment.java)

### 3. Room 离线缓存（SSOT）与列表性能优化
- **重构痛点**：原社区页进入时通过 `do-while` 循环一次性拉取全量分页，并在主流程中串行发起 `N+1` 次评论查询，最后调用 `notifyDataSetChanged()` 全量刷新，弱网与多帖场景下首屏等待长、滑动易掉帧。
- **治理方案**：封装 **Retrofit + OkHttp** 自定义鉴权拦截器（`AuthInterceptor`）与单调时钟耗时拦截器（`TimingInterceptor`），存量 API 均统一复用 `ApiClient` 连接池；引入 **Room** 作为单一可信数据源（SSOT），通过 `Flow<List<PostEntity>>` 驱动社区动态离线秒开；改造为 **滚动触底分页加载** + **单帖评论按需懒加载**；列表层使用 `ListAdapter + DiffUtil`（含 `payloads` 局部刷新）异步差量更新，并在列表滚动期间联动 `Glide` 暂停/恢复图片请求。
- **源码入口**：
  - 网络层与拦截器：[ApiClient.java](src/main/java/com/virhuman/testsdk/net/ApiClient.java)、[AuthInterceptor.kt](src/main/java/com/virhuman/testsdk/net/AuthInterceptor.kt)、[TimingInterceptor.kt](src/main/java/com/virhuman/testsdk/net/TimingInterceptor.kt)、[CommunityApiService.kt](src/main/java/com/virhuman/testsdk/community/data/remote/CommunityApiService.kt)
  - Room 单一数据源：[CareDatabase.kt](src/main/java/com/virhuman/testsdk/community/data/local/CareDatabase.kt)、[PostDao.kt](src/main/java/com/virhuman/testsdk/community/data/local/PostDao.kt)、[PostEntity.kt](src/main/java/com/virhuman/testsdk/community/data/local/PostEntity.kt)
  - 仓库层与差量适配器：[CommunityRepository.kt](src/main/java/com/virhuman/testsdk/community/data/CommunityRepository.kt)、[CommunityPostAdapter.kt](src/main/java/com/virhuman/testsdk/community/ui/CommunityPostAdapter.kt)

### 4. 页面调度与内存泄漏稳定性治理
- **治理方案**：
  - **单 Activity 多 Fragment 生命周期收敛**：`MainContainerActivity` 采用 `hide/show + setMaxLifecycle(STARTED / RESUMED)` 复用四个一级 Tab，避免隐藏页在后台误触发 `onResume`；通过 `onSaveInstanceState` 保存索引，并在进程重建恢复时遍历显式隐藏所有非当前 `Fragment`，彻底解决页面重叠问题。
  - **内存泄漏排查与修复**：Debug 构建集成 `LeakCanary`，结合 Android Studio Profiler 清理原社区页 `static ImageButton` 静态 View 持有（重构为生命周期绑定的 `CommunityAudioPlayer`）、移除 `DecorView` / `ViewTreeObserver.OnGlobalLayoutListener` 未解绑监听以及各页面 `Handler` 延迟任务。
- **源码入口**：
  - Tab 容器调度：[MainContainerActivity.java](src/main/java/com/virhuman/testsdk/ui/MainContainerActivity.java)
  - 生命周期绑定音频与浮层回收：[CommunityAudioPlayer.kt](src/main/java/com/virhuman/testsdk/community/ui/CommunityAudioPlayer.kt)、[CommentOverlayManager.java](src/main/java/com/virhuman/testsdk/utils/CommentOverlayManager.java)、[MessagesFragment.java](src/main/java/com/virhuman/testsdk/fragments/MessagesFragment.java)

### 5. 隐私合规启动与多传感器跌倒监护服务
- **治理方案**：
  - **合规启动与广告时序协调**：严格执行隐私政策弹窗前置授权，未授权前不初始化优量汇 SDK 与传感器/定位后台服务；`SplashActivity` 使用 `AtomicBoolean` 幂等锁与 `3.5s` 超时兜底看门狗协调 `1.8s` 进度动画与激励广告展示时序，杜绝弱网挂起或多次回调重复跳转。
  - **跌倒监护前台服务**：构建 `FallDetectionService` 前台常驻服务，融合加速度计、陀螺仪与计步器多维姿态特征识别跌倒事件；触发告警弹窗后若 **10s 无用户响应**，自动采集位置信息上报云端通知家属。
- **源码入口**：
  - 隐私门禁与启动页时序：[DemoApplication.java](src/main/java/com/virhuman/testsdk/DemoApplication.java)、[SplashActivity.java](src/main/java/com/virhuman/testsdk/ui/SplashActivity.java)
  - 跌倒检测算法与前台服务：[FallDetectionService.java](src/main/java/com/virhuman/testsdk/service/FallDetectionService.java)、[FallDetectionLogic.java](src/main/java/com/virhuman/testsdk/utils/FallDetectionLogic.java)

---

## 技术栈总览

| 维度 | 技术选型 |
| --- | --- |
| 编程语言 | Kotlin 1.9 + Java 17 混编（兼容 Android `minSdk 21`） |
| 架构与响应式 | MVVM + Repository + UDF、**Hilt**、`ViewModel`、`StateFlow`、`Channel`、`repeatOnLifecycle`、`ViewBinding` |
| 网络与本地持久化 | `Retrofit 2`、`OkHttp 3`（自定义鉴权/耗时拦截器）、`Gson`、`Room`（SSOT 离线缓存） |
| 列表与多媒体 | `RecyclerView`（`ListAdapter` + `DiffUtil`）、`Glide 4`、讯飞虚拟人 Avatar SDK + XRTC |
| 系统服务与质量保障 | 前台 `Service`、多传感器融合（加速度计/陀螺仪/计步器）、`LeakCanary 2.14`、`JUnit 4` + `kotlinx-coroutines-test` |

---

## 目录结构

```text
src/
├── main/
│   ├── java/com/virhuman/testsdk/
│   │   ├── avatar/              # 虚拟人显式状态机 (AvatarSessionState) 与会话控制器
│   │   ├── community/
│   │   │   ├── data/            # Room (CareDatabase/PostDao/PostEntity)、Retrofit 接口与 Repository
│   │   │   ├── di/              # Hilt 依赖注入模块 (CommunityModule / IoDispatcher)
│   │   │   └── ui/              # CommunityViewModel、Contract、ListAdapter+DiffUtil、AudioPlayer
│   │   ├── fragments/           # 一级 Tab 视图 (HomeFragment / FeaturesFragment.kt / Messages / Profile)
│   │   ├── net/                 # ApiClient、AuthInterceptor、TimingInterceptor 及存量业务 API
│   │   ├── service/             # FallDetectionService 跌倒监测前台服务
│   │   ├── ui/                  # SplashActivity、MainContainerActivity 及各业务子页面
│   │   └── utils/               # AuthStore、FallDetectionLogic、AvatarUtils、CommentOverlayManager
│   └── res/                     # XML 布局、适老化字号样式与图片资源
└── test/java/com/virhuman/testsdk/
    ├── avatar/                  # 状态机流转与错误码退避重试单元测试
    ├── community/               # ViewModel + Room SSOT 分页与评论懒加载单元测试
    └── net/                     # OkHttp 鉴权拦截器单元测试
```

---

## 本地构建与测试

### 1. 环境要求
- **JDK**：17
- **Android SDK**：Compile SDK 34（Target SDK 33，Min SDK 21）
- **NDK**：`25.2.9519653`（讯飞虚拟人 SDK 包含 `arm64-v8a` 与 `armeabi-v7a` 原生库）

### 2. 服务配置
复制 `local.properties.example` 为 `local.properties`（已被 `.gitignore` 忽略），按需配置后端与讯飞虚拟人凭据：

| 配置项 | 说明 |
| --- | --- |
| `sdk.dir` | 本机 Android SDK 路径 |
| `care.apiBaseUrl` | 业务后端 API 根地址（默认 `http://127.0.0.1:8080/api/app`） |
| `care.alertWsUrl` | 跌倒告警 WebSocket 地址 |
| `care.tutorialVideoUrl` | 适老化视频教程地址 |
| `avatar.appId` / `avatar.apiKey` / `avatar.apiSecret` | 科大讯飞虚拟人交互平台 SDK 凭据 |
| `ylh.appId` / `ylh.posId` | 腾讯优量汇 SDK 凭据（留空时启动页自动跳过广告） |

### 3. 编译与单元测试命令

```powershell
# 运行单元测试（覆盖状态机重试策略、鉴权拦截器、Room SSOT 分页与懒加载）
.\gradlew.bat testDefaultProductDebugUnitTest

# 构建 Debug 安装包
.\gradlew.bat assembleDefaultProductDebug
```

macOS / Linux 环境可将 `.\gradlew.bat` 替换为 `./gradlew`。生成的 APK 位于 `build/outputs/apk/defaultProduct/debug/`。
