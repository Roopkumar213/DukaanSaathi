import json
import unittest
from unittest.mock import patch
import trial
import reasoning
import score


class ReasoningContract(unittest.TestCase):
    def test_actions(self):
        actions = {}
        for schema in reasoning.SCHEMA["anyOf"]:
            for name in schema["properties"]["op"]["enum"]:
                self.assertNotIn(name, actions)
                actions[name] = schema
        self.assertEqual(set(actions), set(trial.OPS))
        sale = actions["sale"]
        self.assertIn("items", sale["required"])
        self.assertEqual(sale["properties"]["items"]["minItems"], 1)
        self.assertIn("qty", sale["properties"]["items"]["items"]["required"])
        self.assertEqual(actions["repay"]["required"], ["op", "customer", "amount"])
        self.assertIn("method", actions["repay"]["properties"])
        self.assertIn("answer", actions["clarify"]["required"])

    def test_final_content_only(self):
        plan = {"op":"repay", "customer":"Test", "amount":20, "method":"UPI"}
        with patch.object(trial, "model", "qwen4a", create=True), patch.object(
            trial.u, "urlopen"
        ) as send:
            send.return_value.__enter__.return_value.read.return_value = json.dumps(
                {"choices":[{"message":{"content":json.dumps(plan),
                                         "reasoning_content":"private-test-marker"},
                             "finish_reason":"stop"}]}
            )
            result, info = trial.completion([{"role":"system","content":"test"}])
            req = send.call_args.args[0]
            self.assertTrue(req.full_url.startswith("http://127.0.0.1:18938/"))
            self.assertTrue(json.loads(req.data)["chat_template_kwargs"]["enable_thinking"])
            self.assertEqual(result, plan)
            self.assertTrue(info["reasoningUsed"])
            self.assertNotIn("private-test-marker", json.dumps(info))

    def test_baselines_independent(self):
        for model in ["sarvam4096","qwen"]:
            self.assertEqual(set(score.load(model)),set(score.tests))

    def test_local_heartbeat(self):
        run = trial.run
        with patch.dict(run.os.environ, KIRANA_LOCAL="1", KIRANA_TIMEOUT="450"), \
             patch.object(run, "seed", return_value=("fake","token")), \
             patch.object(run, "snapshot", return_value={}), \
             patch.object(run.time, "sleep"), patch.object(run, "connect") as connect:
            sock = connect.return_value.__enter__.return_value
            sock.recv.side_effect = ['{"type":"session_ready","model":"test"}',
                                     '{"type":"reply","message":"ok"}']
            row = run.run({"lang":"en","turns":["test"]})
            self.assertIsNone(connect.call_args.kwargs["ping_interval"])
            sock.recv.assert_called_with(timeout=450)
            self.assertEqual(row["answers"][0]["text"],"ok")
