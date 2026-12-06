import json
from threading import Thread
import unittest
from urllib.error import HTTPError
from urllib.request import Request, urlopen

from mock_api import APP, DEMO_CODE, DemoServer


class MockApiTests(unittest.TestCase):
    def setUp(self):
        self.server = DemoServer(("127.0.0.1", 0))
        self.worker = Thread(target=self.server.serve_forever, kwargs={"poll_interval": 0.01})
        self.worker.start()
        self.addCleanup(self.server.server_close)
        self.addCleanup(self.worker.join)
        self.addCleanup(self.server.shutdown)
        self.token = ""

    def request(self, path, body=None):
        headers = {"Authorization": f"Bearer {self.token}"} if self.token else {}
        if body is not None:
            headers["Content-Type"] = "application/json"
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
