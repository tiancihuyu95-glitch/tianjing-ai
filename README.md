# SkyRealm AI

**English** · [简体中文](README.zh-CN.md)

SkyRealm AI is a creative assistant for short videos, visual posts, and copywriting. Start with a template or open a new chat to develop ideas using text, images, and video.

- **Creative templates** — Browse by category or search for a template, then start a chat from its detail page.
- **Multimedia chat** — Send images and videos, track uploads in the chat, and open attachments in a dedicated preview.
- **Profile** — Sign in to manage your profile, check notifications, use invitation or redemption codes, and browse membership plans and benefits.

## App screenshots

| Model catalog | Chat | Profile |
| :---: | :---: | :---: |
| <img src="docs/screenshots/models.png" alt="Model catalog with categories, a template carousel, and a template list" width="240"> | <img src="docs/screenshots/chat.png" alt="Short film template chat with a sample storyboard" width="240"> | <img src="docs/screenshots/profile.png" alt="Profile screen with membership and account options" width="240"> |

The screenshots were captured in the Android emulator. The chat shows demo content.

## Android development

- Application ID `com.tianjing.ai`. Requires Android 7.0 (API 24) or later.
- Uses Kotlin 2.1.21, Kuikly, Android Gradle Plugin 8.7.2, and Gradle Wrapper 8.9.
- Install Android Studio and Android SDK Platform 34. Select Android Studio's bundled JDK as the Gradle JDK.

Clone the repository, open its root directory in Android Studio, run Gradle sync, and launch the `androidApp` module.

```bash
git clone https://github.com/tiancihuyu95-glitch/tianjing-ai.git
cd tianjing-ai
./gradlew :androidApp:assembleDebug
./gradlew :androidApp:testDebugUnitTest
```

The debug APK is written to `androidApp/build/outputs/apk/debug/`. For command-line builds, set the Android SDK path with `ANDROID_HOME` or the `sdk.dir` property in the root `local.properties` file.

### Backend integration

The client uses the project's configured API by default. Set the `appApiUrl` Gradle property to point the debug build at a test environment. Sign-in verification, AI replies, membership, and payments depend on the corresponding backend services.

```bash
./gradlew :androidApp:assembleDebug -PappApiUrl=https://your-api.example.com
```

## Release build

Create `tianjing-ai-signing.properties` in the Gradle user home directory (`~/.gradle/` by default) with your PKCS#12 signing file and credentials.

```properties
storeFile=/absolute/path/to/release.p12
keyAlias=your-key-alias
storePassword=your-store-password
```

```bash
./gradlew :androidApp:assembleRelease
```

The release APK is written to `androidApp/build/outputs/apk/release/`. Keep signing files, passwords, and local SDK settings in your development environment.

## Repository layout

| Directory | Purpose |
| --- | --- |
| [`androidApp/`](androidApp/) | Android screens, API integration, resources, and unit tests |
| [`shared/`](shared/) | Shared Kotlin Multiplatform and Kuikly module |
| [`iosApp/`](iosApp/) | iOS project |
| [`ohosApp/`](ohosApp/) | HarmonyOS project |
| [`static_server/`](static_server/) | Local Kuikly development server |

## Youxiahui (游侠汇)

Youxiahui is an app discovery and community platform for finding apps and games, exploring curated collections, and joining discussions about software, gaming, and digital technology. [Official website](https://uxhui.cc/)

| Home | App discovery | Community |
| :---: | :---: | :---: |
| <img src="docs/screenshots/youxiahui/home.png" alt="Youxiahui home with daily picks and curated collections" width="240"> | <img src="docs/screenshots/youxiahui/apps.png" alt="Youxiahui app recommendations and categories" width="240"> | <img src="docs/screenshots/youxiahui/community.png" alt="Youxiahui community topics and discussions" width="240"> |
