# 天境 AI 开发路线图

[English](../ROADMAP.md) · **简体中文**

## v2.0 已发布

Android 客户端已提供创作模板、多媒体聊天、个人账号及会员页面。仓库提供正式签名 APK、本地登录与文本聊天及模拟结算，以及自动构建、测试和 Lint 检查。[查看发布说明](https://github.com/tiancihuyu95-glitch/tianjing-ai/releases/tag/v2.0)

## v2.0 之后已完成

| 任务 | 交付结果 |
| --- | --- |
| [编写本地演示 API 文档 · #1](https://github.com/tiancihuyu95-glitch/tianjing-ai/issues/1) | 说明演示接口，提供可执行的登录和对话示例。 |
| [本地演示支持图片上传 · #2](https://github.com/tiancihuyu95-glitch/tianjing-ai/issues/2) | 通过本地 API 发送样例图，在独立页预览并返回会话。 |
| [清理 Android Lint 基线 · #3](https://github.com/tiancihuyu95-glitch/tianjing-ai/issues/3) | 修复既有错误，移除基线，并保持 Android Lint 检查。 |

## 后续计划

- 为本地演示加入短视频样例与失败重试场景。
- 增加模拟器冒烟测试，覆盖验证码登录、聊天记录和模拟会员结算。

任务顺序会随贡献反馈和测试结果调整。欢迎[提交功能建议](https://github.com/tiancihuyu95-glitch/tianjing-ai/issues/new?template=feature_request.yml)。
