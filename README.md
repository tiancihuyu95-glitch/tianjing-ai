# SkyRealm AI

**English** · [简体中文](README.zh-CN.md)

SkyRealm AI is a creative assistant for short videos, visual posts, and copywriting. Start with a template or open a new chat to develop ideas using text, images, and video.

[Download the signed APK](https://github.com/tiancihuyu95-glitch/tianjing-ai/releases/latest) · [Android build and test results](https://github.com/tiancihuyu95-glitch/tianjing-ai/actions/workflows/android-ci.yml)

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

### Run the local demo

Start the demo API from the repository root with Python 3.10 or later, and leave it running.

```bash
python3 dev/mock_api.py
```

In a second terminal, start an Android emulator and install the demo build.

```bash
./gradlew :androidApp:installDebug -PappDemo=true
```

Open **天境 AI 演示** (`com.tianjing.ai.demo`). Accept the privacy screen, then sign in with `demo@example.test` or `13800000000` and verification code `123456`. Try a template, send a text message or an image, open the image preview, or place a ¥0 demo membership order. The service returns a sample reply, stores demo data in memory, and simulates checkout locally. Restart the service to reset its data, then sign in again. [Demo API and runnable examples](docs/demo-api.md)

For a USB-connected Android device, run `adb reverse tcp:8765 tcp:8765` and add `-PappApiUrl=http://127.0.0.1:8765` to the install command.

### Backend integration

The client uses the project's configured API by default. Set the `appApiUrl` Gradle property to point the debug build at a test environment. Sign-in verification, AI replies, membership, and payments depend on the corresponding backend services.

```bash
./gradlew :androidApp:assembleDebug -PappApiUrl=https://your-api.example.com
```

### Automated checks

GitHub Actions builds a debug APK, runs Android unit tests and demo API tests, and runs Android Lint with errors treated as build failures. Download the APK and reports from the workflow run. The official APK is signed separately for GitHub Releases.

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
| [`dev/`](dev/) | Local demo API and its tests |

## Contributing

[Report a bug or request a feature](https://github.com/tiancihuyu95-glitch/tianjing-ai/issues/new/choose) · [Open issues](https://github.com/tiancihuyu95-glitch/tianjing-ai/issues) · [Contribution guide](CONTRIBUTING.md) · [Development roadmap](ROADMAP.md)

## License

Geek Fox licenses the original SkyRealm AI client source code in this repository under the [MIT License](LICENSE). Third-party code and dependencies retain their own licenses. Branding, icons, screenshots, videos, fonts, and promotional materials follow their respective rights holders' terms.

---

[Youxiahui showcase](docs/youxiahui.md)
