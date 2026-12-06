# 天境 AI · SkyRealm AI

[English](README.md) · **简体中文**

天境 AI 是一款面向短视频、图文和文案创作的 AI 助手。可以从创作模板开始，也可以直接发起对话，结合文字、图片和视频整理创作想法。

- **创作模板** · 按分类浏览或搜索模板，从模板详情进入创作对话。
- **多媒体对话** · 发送图片和视频，在对话内查看上传进度，打开独立预览页。
- **个人中心** · 登录后管理个人资料、查看通知、使用邀请码或兑换码，以及查看会员套餐和权益。

## App 实际截图

| 大模型 | 聊天页 | 我的 |
| :---: | :---: | :---: |
| <img src="docs/screenshots/models.png" alt="大模型页的分类、模板轮播和列表" width="240"> | <img src="docs/screenshots/chat.png" alt="AI 剧情短片的聊天页与分镜示例" width="240"> | <img src="docs/screenshots/profile.png" alt="我的页面的会员和个人中心入口" width="240"> |

截图来自 Android 模拟器，聊天内容为演示数据。

## Android 开发

- 应用包名 `com.tianjing.ai`，最低支持 Android 7.0（API 24）。
- 使用 Kotlin 2.1.21、Kuikly、Android Gradle Plugin 8.7.2 和 Gradle Wrapper 8.9。
- 安装 Android Studio 和 Android SDK Platform 34，Gradle JDK 选择 Android Studio 自带的 JDK。

克隆项目后，在 Android Studio 打开仓库根目录，完成 Gradle 同步并运行 `androidApp`。

```bash
git clone https://github.com/tiancihuyu95-glitch/tianjing-ai.git
cd tianjing-ai
./gradlew :androidApp:assembleDebug
./gradlew :androidApp:testDebugUnitTest
```

调试 APK 位于 `androidApp/build/outputs/apk/debug/`。使用命令行构建时，可通过 `ANDROID_HOME` 或根目录 `local.properties` 中的 `sdk.dir` 指定本机 Android SDK 路径。

### 联调后端

客户端默认使用项目配置的 API。调试包可通过 Gradle 属性 `appApiUrl` 指向联调环境，登录验证、AI 回复、会员和支付等功能依赖对应的后端服务。

```bash
./gradlew :androidApp:assembleDebug -PappApiUrl=https://your-api.example.com
```

## 正式包构建

在 Gradle 用户目录（默认 `~/.gradle/`）创建 `tianjing-ai-signing.properties`，使用自己的 PKCS#12 签名文件和凭据。

```properties
storeFile=/absolute/path/to/release.p12
keyAlias=your-key-alias
storePassword=your-store-password
```

```bash
./gradlew :androidApp:assembleRelease
```

正式 APK 位于 `androidApp/build/outputs/apk/release/`。签名文件、密码和本机 SDK 配置保存在开发环境中。

## 工程目录

| 目录 | 用途 |
| --- | --- |
| [`androidApp/`](androidApp/) | Android 应用页面、接口、资源与单元测试 |
| [`shared/`](shared/) | Kotlin Multiplatform 和 Kuikly 共享模块 |
| [`iosApp/`](iosApp/) | iOS 工程 |
| [`ohosApp/`](ohosApp/) | HarmonyOS 工程 |
| [`static_server/`](static_server/) | Kuikly 本地调试服务 |

## 开源协议

本仓库中天境 AI 的自有客户端源码由 Geek Fox 依照 [MIT License](LICENSE) 授权。第三方代码与依赖沿用各自的许可。品牌标识、图标、截图、视频、字体及推广素材适用各权利方的授权条款。

## 游侠汇

**`AD`** · 广告

游侠汇是一个面向应用和游戏爱好者的移动社区。你可以从每日精选、专题和热门下载里找到适合工作、学习和娱乐的应用，也可以到论坛分享使用经验，参与安卓、软件、游戏、数码和摄影等话题。

互动和系统通知集中在消息页，个人主页可以浏览图文、回复与合集。签到和完成任务可积累**侠义值**，用于提升等级和解锁对应权益。在「我的装扮」中，可以查看已拥有的装扮，浏览和试戴头像框、勋章等个性化饰品。

[游侠汇官网](https://uxhui.cc/)

### 应用发现与社区

| 首页 | 应用 | 社区 |
| :---: | :---: | :---: |
| <img src="docs/screenshots/youxiahui/home.png" alt="游侠汇首页的每日精选与专题" width="240"> | <img src="docs/screenshots/youxiahui/apps.png" alt="游侠汇应用页的分类与推荐" width="240"> | <img src="docs/screenshots/youxiahui/community.png" alt="游侠汇社区的版块与热门话题" width="240"> |
| 搜索应用、文章或用户，在首页查看每日精选、专题推荐和热门下载。 | 在最新、应用和游戏之间切换，按分类查看推荐并安装感兴趣的应用。 | 进入安卓交流、软件分享、游戏等版块，也可以从热榜找到正在讨论的话题。 |

### 消息与个人主页

| 消息 | 我的 | 侧边栏 |
| :---: | :---: | :---: |
| <img src="docs/screenshots/youxiahui/messages.png" alt="游侠汇消息页的通知分类与对话列表" width="240"> | <img src="docs/screenshots/youxiahui/profile.png" alt="游侠汇个人主页的资料与内容栏目" width="240"> | <img src="docs/screenshots/youxiahui/sidebar.png" alt="游侠汇侧边栏的常用入口和社区工具" width="240"> |
| 集中查看互动、系统通知、访客记录和私聊对话。 | 编辑个人资料，在图文、回复、浏览历史和合集之间切换。 | 快速打开钱包、券包、下载和成就，也能找到帮助反馈与社区工具。 |

### 侠义值与个性装扮

| 侠义值 | 任务中心 | 我的装扮 |
| :---: | :---: | :---: |
| <img src="docs/screenshots/youxiahui/chivalry.png" alt="游侠汇侠义等级、升级进度与权益" width="240"> | <img src="docs/screenshots/youxiahui/task-center.png" alt="游侠汇任务中心的签到日历与任务列表" width="240"> | <img src="docs/screenshots/youxiahui/wardrobe.png" alt="游侠汇装扮图鉴的分类与预览区域" width="240"> |
| 查看当前等级、距离下一等级还差多少侠义值，以及各等级可解锁的权益。 | 在「江湖驿站」查看本周签到记录、领取签到奖励，并浏览新手和日常任务。 | 在装扮图鉴里查看头像框、勋章、炫彩昵称和资料卡，预览装扮效果及已拥有的款式。 |
