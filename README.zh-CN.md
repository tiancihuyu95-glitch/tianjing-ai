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

## 游侠汇

游侠汇是一个应用发现与交流社区，可以浏览应用和游戏、查看每日精选与专题，也可以参与软件分享、游戏和数码科技讨论。[游侠汇官网](https://uxhui.cc/)

| 首页 | 应用 | 社区 |
| :---: | :---: | :---: |
| <img src="docs/screenshots/youxiahui/home.png" alt="游侠汇首页的每日精选与专题" width="240"> | <img src="docs/screenshots/youxiahui/apps.png" alt="游侠汇应用页的分类与推荐" width="240"> | <img src="docs/screenshots/youxiahui/community.png" alt="游侠汇社区的版块与热门话题" width="240"> |
