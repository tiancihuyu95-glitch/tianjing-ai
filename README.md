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

## License

Geek Fox licenses the original SkyRealm AI client source code in this repository under the [MIT License](LICENSE). Third-party code and dependencies retain their own licenses. Branding, icons, screenshots, videos, fonts, and promotional materials follow their respective rights holders' terms.

## Youxiahui (游侠汇)

**`AD`** · Advertisement

Youxiahui is a mobile community for discovering apps and games and sharing what you find. Daily picks and curated collections help you find software for work, study, and entertainment. The community brings together discussions on Android, software, gaming, digital technology, and photography.

The app connects discovery with everyday community activity. You can follow discussions, check replies and system notices in the inbox, and browse posts, replies, and collections from the profile. Check-ins and tasks earn **Chivalry Points** (侠义值), which count toward levels and benefits. The wardrobe lets you browse and preview avatar frames, medals, and other profile decorations.

[Official website](https://uxhui.cc/)

### Discover apps and conversations

| Home | App discovery | Community |
| :---: | :---: | :---: |
| <img src="docs/screenshots/youxiahui/home.png" alt="Youxiahui home with daily picks and curated collections" width="240"> | <img src="docs/screenshots/youxiahui/apps.png" alt="Youxiahui app recommendations and categories" width="240"> | <img src="docs/screenshots/youxiahui/community.png" alt="Youxiahui community topics and discussions" width="240"> |
| Search across apps, articles, and users. The home feed brings together daily picks, featured collections, and popular downloads. | Switch between recent listings, apps, and games. Browse by category and install from a recommendation. | Jump into a topic board, see what people are discussing, or browse the community rankings. |

### Messages and profile

| Inbox | Profile | Sidebar |
| :---: | :---: | :---: |
| <img src="docs/screenshots/youxiahui/messages.png" alt="Youxiahui inbox with notification categories and conversations" width="240"> | <img src="docs/screenshots/youxiahui/profile.png" alt="Youxiahui profile with social activity and content tabs" width="240"> | <img src="docs/screenshots/youxiahui/sidebar.png" alt="Youxiahui sidebar with shortcuts and community tools" width="240"> |
| Check interactions, system notices, profile visits, and private conversations in one place. | Edit your profile and switch between posts, replies, browsing history, and collections. | Open wallet and coupons, find downloads or achievements, and reach help and community tools. |

### Progress and customization

| Chivalry Points | Task center | Wardrobe |
| :---: | :---: | :---: |
| <img src="docs/screenshots/youxiahui/chivalry.png" alt="Youxiahui Chivalry Points level, progress, and benefits" width="240"> | <img src="docs/screenshots/youxiahui/task-center.png" alt="Youxiahui weekly check-in calendar and task list" width="240"> | <img src="docs/screenshots/youxiahui/wardrobe.png" alt="Youxiahui wardrobe with profile decoration categories and preview" width="240"> |
| See your current level, how many points you need for the next one, and which benefits each level unlocks. | See your weekly check-in record, claim check-in rewards, and find beginner and daily tasks. | Browse avatar frames, medals, colorful nicknames, and profile cards. Preview decorations and see which ones you own. |
