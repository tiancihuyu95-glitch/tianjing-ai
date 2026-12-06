# 为天境 AI 贡献

[English](../CONTRIBUTING.md) · **简体中文**

## 选择任务

浏览 [Issues](https://github.com/tiancihuyu95-glitch/tianjing-ai/issues) 和[开发路线图](ROADMAP.zh-CN.md)。第一次参与可以从标记为 [good first issue](https://github.com/tiancihuyu95-glitch/tianjing-ai/labels/good%20first%20issue) 的任务开始。准备处理已有 Issue 时，可以留言说明思路，方便其他贡献者协调。

通过 [Issue 表单](https://github.com/tiancihuyu95-glitch/tianjing-ai/issues/new/choose) 提交问题或功能建议。反馈问题时，请提供 App 版本或提交编号、Android 版本和复现步骤。使用示例输入，公开日志和截图前请移除凭据、个人资料和私密对话内容。

## 配置环境与验证改动

1. Fork 仓库，从 `main` 创建工作分支。
2. 在 Android Studio 中打开项目，使用 Android SDK Platform 34 和 JDK 21，与 [Android CI](../.github/workflows/android-ci.yml) 保持一致。
3. 按照[本地演示步骤](../README.zh-CN.md#运行本地演示)，用示例数据体验登录、模板对话或模拟会员结算。
4. 在仓库根目录执行以下检查。

```bash
./gradlew :androidApp:assembleDebug :androidApp:testDebugUnitTest :androidApp:lintDebug
python3 -m unittest discover -s dev
```

本地演示和演示测试需要 Python 3.10 或更高版本。修改界面时，请在模拟器或设备上验证相关流程，并用演示数据附上截图或录屏。

## 提交 Pull Request

- 将 PR 提交到 `main`，说明改动和验证步骤，并关联对应 Issue。
- 让每次改动聚焦一个主题。构建命令或使用流程发生变化时，同步更新中英文文档。
- 签名文件、API 凭据和本机 SDK 配置请保存在本地。引入第三方材料前，请核对[许可和素材授权范围](../README.zh-CN.md#开源协议)。
