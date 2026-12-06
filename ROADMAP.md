# SkyRealm AI development roadmap

**English** · [简体中文](docs/ROADMAP.zh-CN.md)

## Released in v2.0

The Android client includes the creative template catalog, multimedia chat, and account and membership screens. The repository provides a signed APK, a local demo for sign-in, text chat, and simulated checkout, and Android CI for builds, tests, and Lint. [Release notes](https://github.com/tiancihuyu95-glitch/tianjing-ai/releases/tag/v2.0)

## Open for contribution

| Task | What completion looks like |
| --- | --- |
| [Document the local demo API · #1](https://github.com/tiancihuyu95-glitch/tianjing-ai/issues/1) | Describe the demo endpoints and provide runnable sign-in and chat examples. |
| [Support image uploads in the local demo · #2](https://github.com/tiancihuyu95-glitch/tianjing-ai/issues/2) | Send a sample image, preview it, and return to the conversation using the local API. |
| [Reduce the Android Lint baseline · #3](https://github.com/tiancihuyu95-glitch/tianjing-ai/issues/3) | Fix existing findings in small changes and remove the resolved entries from the baseline. |

## Follow-up work

- After image upload, extend the local demo with short video fixtures and a retry scenario.
- Add emulator smoke tests for verification-code sign-in, chat history, and simulated membership checkout.

The order can change based on contributor feedback and test results. To propose a change, [open a feature request](https://github.com/tiancihuyu95-glitch/tianjing-ai/issues/new?template=feature_request.yml).
