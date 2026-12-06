import json
from base64 import b64decode
from threading import Thread
import unittest
from urllib.error import HTTPError
from urllib.request import Request, urlopen

from mock_api import APP, DEMO_CODE, DemoServer

SAMPLE_PNG = b64decode(
    "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jp1sAAAAASUVORK5CYII="
)


class MockApiTests(unittest.TestCase):
    def setUp(self):
        self.server = DemoServer(("127.0.0.1", 0))
        self.worker = Thread(target=self.server.serve_forever, kwargs={"poll_interval": 0.01})
        self.worker.start()
        self.addCleanup(self.server.server_close)
        self.addCleanup(self.worker.join)
        self.addCleanup(self.server.shutdown)
        self.token = ""

    def request(self, path, body=None, content_type="application/json"):
        headers = {"Authorization": f"Bearer {self.token}"} if self.token else {}
        if body is not None:
            headers["Content-Type"] = content_type
            if content_type == "application/json":
                body = json.dumps(body).encode()
        request = Request(f"http://127.0.0.1:{self.server.server_port}{path}", data=body, headers=headers)
        with urlopen(request, timeout=5) as response:
            if response.headers.get_content_type() == "application/json":
                return json.load(response)["result"]
            return response.read()

    def login(self, code=DEMO_CODE):
        credentials = {"address": "demo@example.test", "code": code}
        self.token = self.request(f"{APP}/auth/email/login", credentials)["token"]

    def test_templates_and_demo_login(self):
        templates = self.request(f"{APP}/templates")
        self.assertTrue(self.request(templates[0]["assets"][0]["url"]).startswith(b"RIFF"))
        with self.assertRaises(HTTPError) as rejected:
            self.login("000000")
        self.addCleanup(rejected.exception.close)
        self.assertEqual(rejected.exception.code, 400)
        self.login()
        self.assertTrue(self.request(f"{APP}/me")["profileCompleted"])

    def test_chat_stream_and_history(self):
        self.login()
        messages = f"{APP}/conversations/sample/messages"
        payload = {"requestKey": "sample-request", "text": "请写一个分镜", "templateId": "demo-3"}
        message_id = self.request(messages, payload)["messageId"]
        self.assertEqual(self.request(messages, payload)["messageId"], message_id)
        reply = f"{messages}/{message_id}/reply"
        self.assertIn(b'"type": "done"', self.request(reply, {}))
        self.request(reply, {})
        saved = self.request(f"{messages}?after={message_id}")["items"]
        self.assertEqual([row["role"] for row in saved], ["assistant"])

    def upload_image(self, payload=SAMPLE_PNG):
        boundary = "tj-demo-upload"
        metadata = '{"requestKey":"sample-image","templateId":"demo-3","text":""}'
        # An iterable uses chunked transfer like the Android multipart request.
        chunks = [
            f'--{boundary}\r\nContent-Disposition: form-data; name="metadata"\r\n\r\n{metadata}\r\n'.encode(),
            f'--{boundary}\r\nContent-Disposition: form-data; name="attachment"; filename="sample.png"\r\n'
            'Content-Type: application/octet-stream\r\n\r\n'.encode(),
            payload,
            f'\r\n--{boundary}--\r\n'.encode(),
        ]
        return self.request(
            f"{APP}/conversations/images/messages", chunks, f"multipart/form-data; boundary={boundary}",
        )

    def test_chunked_image_upload_and_preview_from_history(self):
        self.login()
        messages = f"{APP}/conversations/images/messages"
        upload = self.upload_image()
        self.assertEqual(self.upload_image(), upload)
        self.request(f"{messages}/{upload['messageId']}/reply", {})
        user, reply = self.request(messages)["items"]
        self.assertEqual(user["attachmentName"], "sample.png")
        self.assertEqual(user["mime"], "image/png")
        self.assertEqual(reply["role"], "assistant")
        self.assertEqual(len(self.server.images), 1)
        self.token = ""
        self.assertEqual(self.request(user["attachmentUrl"]), SAMPLE_PNG)

    def test_upload_rejects_non_image_payload(self):
        self.login()
        with self.assertRaises(HTTPError) as rejected:
            self.upload_image(b"not an image")
        self.addCleanup(rejected.exception.close)
        self.assertEqual(rejected.exception.code, 415)
        self.assertEqual(self.request(f"{APP}/conversations/images/messages")["items"], [])

    def test_free_checkout_is_idempotent(self):
        self.login()
        credits = self.request(f"{APP}/wallet")["availableCredits"]
        order = {"planId": "demo-week", "requestId": "sample-request"}
        self.assertEqual(self.request(f"{APP}/membership/quote", order)["payableCents"], 0)
        created = self.request(f"{APP}/membership/orders", order)
        self.assertEqual(created["status"], "paid")
        self.assertEqual(self.request(f"{APP}/membership/orders", order), created)
        self.assertEqual(self.request(f"{APP}/wallet")["availableCredits"], credits + 20)
        self.assertEqual(self.request(f"{APP}/payments/providers"), [])
