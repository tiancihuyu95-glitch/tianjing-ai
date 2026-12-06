# Contributing to SkyRealm AI

**English** · [简体中文](docs/CONTRIBUTING.zh-CN.md)

## Find something to work on

Browse the [open issues](https://github.com/tiancihuyu95-glitch/tianjing-ai/issues) and the [roadmap](ROADMAP.md). For a first contribution, look for [good first issues](https://github.com/tiancihuyu95-glitch/tianjing-ai/labels/good%20first%20issue). If you plan to tackle an existing issue, leave a short comment about your approach so others can coordinate.

Use the [issue forms](https://github.com/tiancihuyu95-glitch/tianjing-ai/issues/new/choose) to report a bug or propose a feature. For a bug, include the build version or commit, Android version, and steps to reproduce. Use sample inputs and remove credentials, personal details, and private chat contents from logs and screenshots before posting.

## Set up and verify a change

1. Fork the repository and create a branch from `main`.
2. Open the project with Android Studio. Use Android SDK Platform 34 and JDK 21, matching [Android CI](.github/workflows/android-ci.yml).
3. Follow the [local demo setup](README.md#run-the-local-demo) to exercise sign-in, a template chat, or a simulated membership order using sample data.
4. Run the checks below from the repository root.

```bash
./gradlew :androidApp:assembleDebug :androidApp:testDebugUnitTest :androidApp:lintDebug
python3 -m unittest discover -s dev
```

Use Python 3.10 or later for the demo and its tests. For UI changes, verify the affected flow on an emulator or device and capture a screenshot or recording with demo data.

## Open a pull request

- Target `main`, describe the change and how you tested it, and link the relevant issue.
- Keep the diff focused. Update the English and Simplified Chinese docs together when a command or workflow changes.
- Keep signing files, API credentials, and local SDK settings out of the patch. See the [license and asset scope](README.md#license) before adding third-party materials.
