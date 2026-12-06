# 天境 AI · SkyRealm AI

[English](README.md) · **简体中文**

天境 AI 是一款面向短视频、图文和文案创作的 AI 助手。可以从创作模板开始，也可以直接发起对话，结合文字、图片和视频整理创作想法。

[下载正式签名 APK](https://github.com/tiancihuyu95-glitch/tianjing-ai/releases/latest) · [Android 自动构建与检查](https://github.com/tiancihuyu95-glitch/tianjing-ai/actions/workflows/android-ci.yml)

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

### 运行本地演示

使用 Python 3.10 或更高版本，在仓库根目录启动演示 API，并保持终端运行。

```bash
python3 dev/mock_api.py
```

打开 Android 模拟器，在另一个终端安装演示版。

```bash
./gradlew :androidApp:installDebug -PappDemo=true
```

打开 **天境 AI 演示**（`com.tianjing.ai.demo`），同意隐私提示后，使用 `demo@example.test` 或 `13800000000` 登录，验证码为 `123456`。可进入模板、发送文本和图片、打开图片预览，或体验 ¥0 演示会员订单。服务返回示例回复、在内存中保存演示数据，并在本地模拟结算。重启服务可清空数据，之后重新登录即可。[演示 API 与可运行示例](docs/demo-api.zh-CN.md)

如果使用 USB 连接的 Android 设备，先运行 `adb reverse tcp:8765 tcp:8765`，再在安装命令后加上 `-PappApiUrl=http://127.0.0.1:8765`。

### 联调后端

客户端默认使用项目配置的 API。调试包可通过 Gradle 属性 `appApiUrl` 指向联调环境，登录验证、AI 回复、会员和支付等功能依赖对应的后端服务。

```bash
./gradlew :androidApp:assembleDebug -PappApiUrl=https://your-api.example.com
```

### 自动化检查

GitHub Actions 自动构建调试 APK、运行 Android 单元测试和演示 API 测试，并执行 Android Lint。遇到 Lint 错误时构建会失败。每次运行都可下载构建产物和检查报告。GitHub Releases 提供单独签名的正式 APK。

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
| [`dev/`](dev/) | 本地演示 API 与测试 |

## 参与贡献

[反馈问题或建议](https://github.com/tiancihuyu95-glitch/tianjing-ai/issues/new/choose) · [查看 Issues](https://github.com/tiancihuyu95-glitch/tianjing-ai/issues) · [贡献指南](docs/CONTRIBUTING.zh-CN.md) · [开发路线图](docs/ROADMAP.zh-CN.md)

## 开源协议

本仓库中天境 AI 的自有客户端源码由 Geek Fox 依照 [MIT License](LICENSE) 授权。第三方代码与依赖沿用各自的许可。品牌标识、图标、截图、视频、字体及推广素材适用各权利方的授权条款。

---

[游侠汇项目展示](docs/youxiahui.zh-CN.md)
