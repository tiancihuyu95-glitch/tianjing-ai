# 本地演示 API

[English](demo-api.md) · **简体中文** · [运行 Android 演示版](../README.zh-CN.md#运行本地演示)

安装 Python 3.10 或更高版本，在仓库根目录运行 `python3 dev/mock_api.py`。电脑端访问 `http://127.0.0.1:8765`，Android 模拟器访问 `http://10.0.2.2:8765`。

本地服务使用示例模板、固定回复和模拟套餐。验证码为 `123456`，登录后返回临时令牌。会员结算金额为 ¥0，发放演示算力。账号会话、对话、订单和图片保存在内存中，重启本地服务后清空。

## 接口一览

下表路径以 `/api/app` 为前缀。需要登录的接口请带上 `Authorization: Bearer <token>`。JSON 响应包含 `code`、`message`，返回数据放在 `result` 中。

| 流程 | 方法与路径 | 演示数据 |
| --- | --- | --- |
| 验证码 | `POST /auth/sms/code`、`POST /auth/email/code` | 返回 `retryAfter`，使用固定演示验证码。 |
| 登录 | `POST /auth/sms/login`、`POST /auth/email/login` | 提供 `address` 和 `code`，获取 `token` 和 `expiresIn`。 |
| 模板 | `GET /template-groups`、`GET /templates`、`GET /templates/{id}` | 返回演示模板、分组和随项目提供的封面。 |
| 会话 | `GET /conversations`、`GET /conversations/{id}/messages` | 登录后查看会话和消息记录。消息接口可传 `after` 从某条消息后开始读取。 |
| 发消息 | `POST /conversations/{id}/messages` | 登录后发送 JSON 文本或 multipart 图片，返回 `messageId`。同一会话重复提交同一个 `requestKey` 会返回原消息 ID。 |
| 取回复 | `POST /conversations/{id}/messages/{messageId}/reply` | 登录后返回 SSE 示例文本和完成事件，同时保存到聊天记录。 |
| 图片预览 | `GET /demo-images/{id}` | 使用聊天记录里的本地预览地址获取图片字节。 |
| 会员 | `GET /membership/plans`、`POST /membership/quote`、`POST /membership/orders`、`GET /wallet` | 查看演示套餐、¥0 报价和模拟订单。报价、下单和钱包需要登录。 |

可直接复制 [curl 登录与对话示例](demo-api.md#run-a-text-chat-with-curl) 和 [图片上传示例](demo-api.md#upload-and-preview-an-image)。

## 在 App 内验证图片预览

1. 打开演示版，登录后从模板进入聊天。
2. 点击 **＋ → 图片**，选择一张样例图并发送，确认消息中显示上传状态。
3. 点击发出的图片打开预览，返回聊天后仍可查看原消息。
4. 从「最近对话」重新进入，确认聊天记录中的图片仍能预览。

图片请求使用 multipart 格式，`metadata` 为 JSON，`attachment` 为图片字节。支持 JPEG、PNG、GIF 和 WebP，单张上限 5 MiB，每次运行最多保存 32 MiB 图片。重启服务会清空这些临时图片。
