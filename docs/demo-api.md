# Local demo API

**English** · [简体中文](demo-api.zh-CN.md) · [Run the Android demo](../README.md#run-the-local-demo)

Run `python3 dev/mock_api.py` from the repository root with Python 3.10 or later. The demo listens on `127.0.0.1:8765` by default. Use that address from your computer, or `10.0.2.2:8765` from the Android emulator.

The demo uses synthetic templates, replies, and prices. Its fixed verification code is `123456`, and a successful sign-in issues a temporary local bearer token. Checkout grants sample credits at ¥0. Sessions, conversations, orders, and uploaded images are held in memory and are cleared when the demo server restarts.

## Endpoints

Paths below are relative to `/api/app`. Call authenticated routes with `Authorization: Bearer <token>`. JSON responses wrap the payload in `result` and include a numeric `code` and a `message`.

| Flow | Method and path | Demo result |
| --- | --- | --- |
| Verification | `POST /auth/sms/code`, `POST /auth/email/code` | `retryAfter`. Use the fixed demo code. |
| Sign-in | `POST /auth/sms/login`, `POST /auth/email/login` | Send `address` and `code` to get `token` and `expiresIn`. |
| Catalog | `GET /template-groups`, `GET /templates`, `GET /templates/{id}` | Demo groups, templates, and bundled cover URLs. |
| Conversation list | `GET /conversations` | Authenticated list of demo conversations. |
| Send a message | `POST /conversations/{id}/messages` | Authenticated JSON or multipart request. Returns `messageId`. A repeated `requestKey` for that conversation returns the original ID. |
| Receive a reply | `POST /conversations/{id}/messages/{messageId}/reply` | Authenticated server-sent events with `delta` and `done` events. The reply is also saved in history. |
| Read history | `GET /conversations/{id}/messages?after={messageId}` | Authenticated list of messages. Omit `after` to read from the beginning. |
| View an image | `GET /demo-images/{id}` | The local preview URL in message history serves the image bytes with its MIME type. |
| Check a plan | `GET /membership/plans`, `POST /membership/quote` | Demo catalog and authenticated quote for `demo-week` at ¥0. |
| Checkout | `POST /membership/orders`, `GET /wallet` | Authenticated simulated order and demo balance. Reuse the same `requestId` when retrying an order. |

## Run a text chat with curl

Keep the server running in its own terminal. Run this example in a second terminal from the repository root.

```bash
api=http://127.0.0.1:8765/api/app
address=demo@example.test

curl -fsS "$api/auth/email/code" -H 'Content-Type: application/json' \
  --data "{\"address\":\"$address\",\"purpose\":\"login\"}"

token=$(curl -fsS "$api/auth/email/login" -H 'Content-Type: application/json' \
  --data "{\"address\":\"$address\",\"code\":\"123456\"}" \
  | python3 -c 'import json, sys; print(json.load(sys.stdin)["result"]["token"])')
auth="Authorization: Bearer $token"
chat=$(python3 -c 'import uuid; print(uuid.uuid4().hex)')
messages="$api/conversations/$chat/messages"

message=$(curl -fsS "$messages" -H "$auth" -H 'Content-Type: application/json' \
  --data '{"requestKey":"text-1","templateId":"demo-3","templateTitle":"Short film","text":"Create a three-shot storyboard."}' \
  | python3 -c 'import json, sys; print(json.load(sys.stdin)["result"]["messageId"])')

curl -fsSN "$messages/$message/reply" -H "$auth" -H 'Content-Type: application/json' --data '{}'
curl -fsS "$messages?after=$message" -H "$auth"
```

## Upload and preview an image

In the Android demo, open a template chat, select **＋ → 图片**, choose a sample image, and tap Send. Watch the upload indicator, tap the sent image to open its preview, and use Back to return to the same conversation. Reopen the chat from **最近对话** to verify that the preview also loads from message history.

The Android client sends a multipart request with JSON in the `metadata` field and image bytes in the `attachment` field. The demo accepts JPEG, PNG, GIF, and WebP up to 5 MiB per image, with up to 32 MiB of in-memory images per server process. The preview URL stays available while the server is running. Use sample media when sharing the demo.

The curl equivalent reuses the shell variables from the text-chat example.

```bash
sample=androidApp/src/main/res/drawable-nodpi/model_cover_03.webp
image_message=$(curl -fsS "$messages" -H "$auth" \
  -F 'metadata={"requestKey":"image-1","templateId":"demo-3","templateTitle":"Short film","text":""}' \
  -F "attachment=@$sample;type=application/octet-stream" \
  | python3 -c 'import json, sys; print(json.load(sys.stdin)["result"]["messageId"])')

image_path=$(curl -fsS "$messages?after=$message" -H "$auth" \
  | python3 -c 'import json, sys; print(next(row["attachmentUrl"] for row in json.load(sys.stdin)["result"]["items"] if "attachmentUrl" in row))')
preview_url="http://127.0.0.1:8765$image_path"
printf 'Preview URL: %s\n' "$preview_url"
curl -fsSN "$messages/$image_message/reply" -H "$auth" -H 'Content-Type: application/json' --data '{}'
```
