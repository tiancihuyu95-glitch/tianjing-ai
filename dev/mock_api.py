"""Loopback-only demo API for the Android client's development build."""

import argparse
from datetime import datetime, timezone
from email import policy
from email.parser import BytesParser
from http.server import BaseHTTPRequestHandler, HTTPServer
import json
from pathlib import Path
import re
from urllib.parse import parse_qs, urlsplit
from uuid import uuid4


APP = "/api/app"
DEMO_CODE = "123456"
MAX_JSON_BYTES = 64 * 1024
MAX_IMAGE_BYTES = 5 * 1024 * 1024
MAX_STORED_IMAGE_BYTES = 32 * 1024 * 1024
COVER_ROOT = Path(__file__).resolve().parents[1] / "androidApp/src/main/res/drawable-nodpi"
TEMPLATES = [
    {
        "id": f"demo-{index}",
        "title": title,
        "subtitle": subtitle,
        "groupId": "demo",
        "groupName": "趋势爆款",
        "cornerLabel": label,
        "assets": [{"role": "cover", "url": f"{APP}/demo-covers/model_cover_0{index}.webp"}],
        "badges": [{"label": "本地演示"}],
        "modelDetails": [{"modelId": "local-demo", "displayName": "本地演示"}],
    }
    for index, (title, label, subtitle) in enumerate(
        [
            ("AI 剧情短片", "短剧", "将一个故事梗概拆解成分镜和画面提示词。"),
            ("动物寓言短剧", "动画", "用拟人的动物角色写一个寓言故事。"),
            ("萌宠短视频", "宠物", "为宠物的日常设计近景、动作和旁白。"),
        ],
        start=3,
    )
]
PLAN = {
    "id": "demo-week",
    "name": "演示周卡",
    "groupName": "本地演示",
    "priceCents": 0,
    "durationDays": 7,
    "bonusCredits": 20,
    "benefits": ["查看会员与下单流程", "领取演示算力"],
}
REPLY = (
    "本地演示分镜\n\n"
    "1. 远景交代场景，让观众第一眼看到主角与环境的关系。\n"
    "2. 切近景，用一个动作呈现主角的目标和遇到的阻碍。\n"
    "3. 回到中景，用环境或光线的变化收束故事。"
)
PUBLIC_GET = {
    "/health": {"mode": "local-demo"},
    f"{APP}/config": {"basic": {
        "appName": "天境 AI 演示",
        "userAgreement": "本地演示使用临时数据，重启服务后清空。",
        "privacyPolicy": "演示数据保存在本机服务内存中。",
    }},
    f"{APP}/templates": TEMPLATES,
    f"{APP}/template-groups": [{"id": "demo", "name": "趋势爆款"}],
    f"{APP}/membership/plans": [PLAN],
    f"{APP}/membership/guide": {
        "comparisons": [],
        "purchaseNotices": [{"title": "演示订单", "content": "演示周卡金额为 ¥0。"}],
    },
    **{f"{APP}/{path}": [] for path in (
        "recharges/products", "payments/providers", "barrages", "courses", "course-categories",
        "agent-models", "faqs", "video-reverse",
    )},
    f"{APP}/updates/android": {},
}
AUTH_GET = {
    f"{APP}/account/status": {},
    f"{APP}/chat-projects": {"items": []},
    f"{APP}/me/coupons": {"items": []},
    f"{APP}/me/messages": {"items": [], "unreadCount": 0},
    f"{APP}/me/used-models": {},
}


class InvalidBody(ValueError):
    def __init__(self, status, message):
        super().__init__(message)
        self.status = status


def parse_metadata(payload):
    try:
        data = json.loads(payload)
    except ValueError as error:
        raise InvalidBody(400, "请提供有效的演示请求") from error
    if not isinstance(data, dict):
        raise InvalidBody(400, "请提供有效的演示请求")
    return data


def image_mime(payload):
    if payload.startswith(b"\x89PNG\r\n\x1a\n"):
        return "image/png"
    if payload.startswith(b"\xff\xd8\xff"):
        return "image/jpeg"
    if payload.startswith((b"GIF87a", b"GIF89a")):
        return "image/gif"
    if payload.startswith(b"RIFF") and payload[8:12] == b"WEBP":
        return "image/webp"
    raise InvalidBody(415, "演示版支持 PNG、JPEG、GIF 或 WebP 图片")


class DemoServer(HTTPServer):
    def __init__(self, address):
        super().__init__(address, DemoHandler)
        self.sessions = set()
        self.conversations = {}
        self.images = {}
        self.orders = {}
        self.profile = {"userId": "demo-user", "nickname": "演示创作者", "profileCompleted": True}
        self.credits = 100
        self.days = 7

    def get_request(self):
        connection, address = super().get_request()
        connection.settimeout(15)
        return connection, address

    def save_image(self, name, mime, payload):
        if sum(len(data) for _, data in self.images.values()) + len(payload) > MAX_STORED_IMAGE_BYTES:
            raise InvalidBody(507, "演示图片空间已满，重启本地服务后重试")
        image_id = uuid4().hex
        self.images[image_id] = (mime, payload)
        return {"attachmentUrl": f"{APP}/demo-images/{image_id}", "attachmentName": name, "mime": mime}

    def wallet(self):
        return {
            "membershipActive": True,
            "membershipPermanent": False,
            "membershipRemainingMs": self.days * 86_400_000,
            "remainingDays": self.days,
            "availableCredits": self.credits,
        }


class DemoHandler(BaseHTTPRequestHandler):
    def send_body(self, payload, content_type, status=200):
        self.send_response(status)
        self.send_header("Content-Type", content_type)
        self.send_header("Content-Length", str(len(payload)))
        self.end_headers()
        if payload:
            self.wfile.write(payload)

    def respond(self, result=None, *, status=200, message=""):
        payload = {"code": status, "result": result, "message": message}
        self.send_body(json.dumps(payload, ensure_ascii=False).encode(), "application/json; charset=utf-8", status)

    def authorized(self):
        token = self.headers.get("Authorization", "").removeprefix("Bearer ")
        if token in self.server.sessions:
            return token
        self.respond(status=401, message="请先使用演示验证码登录")
        return None

    def read_exact(self, length):
        data = self.rfile.read(length)
        if len(data) != length:
            raise InvalidBody(400, "演示请求未完整发送")
        return data

    def read_body(self, limit):
        try:
            transfer = self.headers.get("Transfer-Encoding")
            if transfer is None:
                length = self.headers.get("Content-Length", "")
                if not length.isascii() or not length.isdecimal() or len(length) > 10:
                    raise InvalidBody(400, "演示请求长度无效")
                length = int(length)
                if length > limit:
                    raise InvalidBody(413, "演示请求超过大小限制")
                return self.read_exact(length)
            if transfer.lower() != "chunked" or "Content-Length" in self.headers:
                raise InvalidBody(400, "演示请求传输方式无效")

            payload = bytearray()
            while True:
                line = self.rfile.readline(256)
                chunk = re.fullmatch(rb"([0-9a-fA-F]{1,8})(?:;[^\r\n]*)?\r\n", line)
                if chunk is None:
                    raise InvalidBody(400, "演示请求分块无效")
                size = int(chunk[1], 16)
                if size == 0:
                    # The Android client ends the request with an empty trailer.
                    if self.read_exact(2) != b"\r\n":
                        raise InvalidBody(400, "演示请求分块无效")
                    return bytes(payload)
                if len(payload) + size > limit:
                    raise InvalidBody(413, "演示请求超过大小限制")
                payload.extend(self.read_exact(size))
                if self.read_exact(2) != b"\r\n":
                    raise InvalidBody(400, "演示请求分块无效")
        except TimeoutError as error:
            raise InvalidBody(408, "演示请求等待超时") from error

    def json_body(self):
        try:
            if self.headers.get_content_type() != "application/json":
                raise InvalidBody(415, "请使用 JSON 提交演示请求")
            return parse_metadata(self.read_body(MAX_JSON_BYTES))
        except InvalidBody as error:
            self.respond(status=error.status, message=str(error))
            return None

    def image_message(self):
        boundary = self.headers.get_boundary()
        if not boundary or not re.fullmatch(r"[A-Za-z0-9'()+_,./:=?-]{1,70}", boundary):
            raise InvalidBody(400, "演示图片上传缺少有效的 multipart boundary")
        body = self.read_body(MAX_IMAGE_BYTES + MAX_JSON_BYTES)
        header = f'Content-Type: multipart/form-data; boundary="{boundary}"\r\n\r\n'.encode()
        parts = BytesParser(policy=policy.default).parsebytes(header + body)
        fields = {}
        for part in parts.iter_parts():
            name = part.get_param("name", header="Content-Disposition")
            if part.get_content_disposition() == "form-data" and name in ("metadata", "attachment"):
                if name in fields or part.is_multipart():
                    raise InvalidBody(400, "演示图片上传字段无效")
                fields[name] = part
        if parts.defects or fields.keys() != {"metadata", "attachment"}:
            raise InvalidBody(400, "演示图片上传需要 metadata 和 attachment 两个字段")
        metadata = fields["metadata"].get_payload(decode=True)
        if len(metadata) > MAX_JSON_BYTES:
            raise InvalidBody(413, "演示请求超过大小限制")
        attachment = fields["attachment"]
        payload = attachment.get_payload(decode=True)
        if len(payload) > MAX_IMAGE_BYTES:
            raise InvalidBody(413, "演示图片不能超过 5 MiB")
        name = (attachment.get_filename() or "demo-image").replace("\\", "/").rsplit("/", 1)[-1]
        return parse_metadata(metadata), (name[:200], image_mime(payload), payload)

    def do_GET(self):
        url = urlsplit(self.path)
        path = url.path
        if path in PUBLIC_GET:
            return self.respond(PUBLIC_GET[path])
        if path in (f"{APP}/announcements/popups/stream", f"{APP}/updates/android/stream"):
            return self.send_body(b"", "text/event-stream", 204)
        if re.fullmatch(rf"{APP}/demo-covers/model_cover_0[345]\.webp", path):
            return self.send_body((COVER_ROOT / path.rsplit("/", 1)[1]).read_bytes(), "image/webp")
        image_route = re.fullmatch(rf"{APP}/demo-images/([0-9a-f]{{32}})", path)
        if image_route:
            image = self.server.images.get(image_route[1])
            if image is None:
                return self.respond(status=404, message="演示图片已清空或不存在")
            mime, payload = image
            return self.send_body(payload, mime)
        if path.startswith(f"{APP}/templates/"):
            template_id = path.rsplit("/", 1)[1]
            for template in TEMPLATES:
                if template["id"] == template_id:
                    return self.respond(template)
            return self.respond(status=404, message="演示模板不存在")
        if not self.authorized():
            return
        if path in AUTH_GET:
            return self.respond(AUTH_GET[path])
        if path == f"{APP}/me":
            return self.respond({**self.server.profile, **self.server.wallet()})
        if path == f"{APP}/wallet":
            return self.respond(self.server.wallet())
        if path == f"{APP}/account/socket":
            # The Android client uses the wallet endpoint when a socket cannot connect.
            return self.send_body(b"", "text/plain", 426)
        if path == f"{APP}/me/messages/stream":
            return self.send_body(b"", "text/event-stream", 204)
        if path == f"{APP}/conversations":
            rows = [chat["summary"] for chat in reversed(self.server.conversations.values())]
            return self.respond({"items": rows, "total": len(rows)})
        match = re.fullmatch(rf"{APP}/conversations/([\w-]+)/messages", path)
        if match:
            chat = self.server.conversations.get(match[1], {})
            after = parse_qs(url.query).get("after", [""])[0]
            rows = [row for row in chat.get("messages", []) if int(row["id"]) > (int(after) if after.isdecimal() else 0)]
            return self.respond({"items": rows, "hasMore": False})
        self.respond(status=404, message="接口不存在")

    def do_POST(self):
        path = urlsplit(self.path).path
        if path in (f"{APP}/auth/sms/code", f"{APP}/auth/email/code"):
            return self.respond({"retryAfter": 0})
        if path == f"{APP}/auth/email/check":
            return self.respond({})
        if path in (f"{APP}/auth/sms/login", f"{APP}/auth/email/login", f"{APP}/auth/email/register"):
            data = self.json_body()
            if data is None:
                return
            if data.get("code") != DEMO_CODE or not data.get("address"):
                return self.respond(status=400, message="请输入本地演示验证码 123456")
            token = uuid4().hex
            self.server.sessions.add(token)
            return self.respond({"token": token, "expiresIn": 86_400})

        token = self.authorized()
        if not token:
            return
        if path == f"{APP}/auth/logout":
            self.server.sessions.remove(token)
            return self.respond({})
        if path == f"{APP}/chat/send-diagnostics":
            return self.respond({})
        message_route = re.fullmatch(rf"{APP}/conversations/([\w-]+)/messages", path)
        if message_route:
            return self.send_message(message_route[1])
        reply_route = re.fullmatch(rf"{APP}/conversations/([\w-]+)/messages/(\d+)/reply", path)
        if reply_route:
            return self.stream_reply(reply_route[1], reply_route[2])
        if path in (f"{APP}/membership/quote", f"{APP}/membership/orders"):
            return self.membership(path)
        payment = re.fullmatch(rf"{APP}/payments/([\w-]+)/(refresh|launch)", path)
        if payment and payment[1] in self.server.orders:
            return self.respond(self.server.orders[payment[1]])
        self.respond(status=404, message="接口不存在")

    def send_message(self, conversation_id):
        image = None
        try:
            if self.headers.get_content_type() == "multipart/form-data":
                data, image = self.image_message()
            else:
                data = self.json_body()
        except InvalidBody as error:
            return self.respond(status=error.status, message=str(error))
        if data is None:
            return
        body = data.get("text", "")
        key = data.get("requestKey")
        if not isinstance(body, str) or (not body.strip() and image is None) or not isinstance(key, str) or not key:
            return self.respond(status=400, message="请输入演示文本或选择一张图片")
        chat = self.server.conversations.get(conversation_id)
        if chat and key in chat["requests"]:
            return self.respond({"messageId": chat["requests"][key]})
        try:
            attachment = self.server.save_image(*image) if image else {}
        except InvalidBody as error:
            return self.respond(status=error.status, message=str(error))
        if chat is None:
            chat = {"messages": [], "requests": {}, "replies": {}, "summary": {}}
            self.server.conversations[conversation_id] = chat
        rows = chat["messages"]
        title = data.get("templateTitle") or "演示对话"
        message_id = str(len(rows) + 1)
        rows.append({"id": message_id, "text": body, "role": "user", "replyState": "generating", **attachment})
        chat["requests"][key] = message_id
        chat["summary"] = {
            "id": conversation_id, "templateId": data.get("templateId"), "templateTitle": title,
            "title": title, "lastMessage": body.strip() or "[图片]", "lastRole": "user",
            "lastMessageAt": datetime.now(timezone.utc).isoformat(timespec="seconds"),
        }
        self.respond({"messageId": message_id})

    def stream_reply(self, conversation_id, message_id):
        chat = self.server.conversations.get(conversation_id)
        if not chat or message_id not in chat["requests"].values():
            return self.respond(status=404, message="演示消息不存在")
        rows = chat["messages"]
        if message_id not in chat["replies"]:
            original = next(row for row in rows if row["id"] == message_id)
            original["replyState"] = "complete"
            reply = {
                "id": str(len(rows) + 1), "text": REPLY, "role": "assistant",
                "model": "本地演示", "replyState": "complete",
            }
            rows.append(reply)
            chat["replies"][message_id] = reply
            chat["summary"].update(lastMessage=REPLY, lastRole="assistant")
        events = [{"type": "delta", "value": REPLY}, {"type": "done"}]
        payload = "".join(f"data: {json.dumps(event, ensure_ascii=False)}\n\n" for event in events)
        self.send_body(payload.encode(), "text/event-stream; charset=utf-8")

    def membership(self, path):
        data = self.json_body()
        if data is None:
            return
        if data.get("planId") != PLAN["id"]:
            return self.respond(status=404, message="演示套餐不存在")
        quote = {
            "planName": PLAN["name"], "durationDays": PLAN["durationDays"],
            "bonusCredits": PLAN["bonusCredits"], "originalCents": 0, "payableCents": 0,
        }
        if path.endswith("/quote"):
            return self.respond(quote)
        request_id = data.get("requestId")
        if not isinstance(request_id, str) or not re.fullmatch(r"[\w-]{1,80}", request_id):
            return self.respond(status=400, message="演示订单编号无效")
        order_no = f"demo-{request_id}"
        if order_no not in self.server.orders:
            self.server.orders[order_no] = {**quote, "orderNo": order_no, "status": "paid"}
            self.server.credits += PLAN["bonusCredits"]
            self.server.days += PLAN["durationDays"]
        self.respond(self.server.orders[order_no])


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--port", type=int, default=8765)
    options = parser.parse_args()
    with DemoServer(("127.0.0.1", options.port)) as server:
        print(f"Local demo API at http://127.0.0.1:{server.server_port}", flush=True)
        try:
            server.serve_forever()
        except KeyboardInterrupt:
            pass
