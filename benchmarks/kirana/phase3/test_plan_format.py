import json
import unittest
from unittest.mock import patch
import trial


class PlannerFormat(unittest.TestCase):
    def request(self, text, model="qwen"):
        with patch.object(trial, "model", model, create=True), patch.object(
            trial.u, "urlopen"
        ) as send, patch.dict(trial.os.environ, {"SARVAM_API_KEY": ""}):
            send.return_value.__enter__.return_value.read.return_value = json.dumps(
                {"choices": [{"message": {"content": text}, "finish_reason": "stop"}]}
            )
            plan, _ = trial.completion([])
            return plan, json.loads(send.call_args.args[0].data)

    def test_local_schema(self):
        obj = {"op": "lookup", "items": [{"name": "Rice"}]}
        plan, params = self.request(json.dumps(obj))
        self.assertEqual(obj, plan)
        schema = params["response_format"]["json_schema"]["schema"]
        self.assertEqual(["op"], schema["required"])
        self.assertFalse(schema["additionalProperties"])
        self.assertIn("lookup", schema["properties"]["op"]["enum"])

    def test_bad_actions(self):
        for text in ['{"tool":"lookup"}', '{"op":"low","tool":"lookup"}',
                     '{"op":"invented"}', '{"op":']:
            self.assertEqual(self.request(text)[0], {"op":"invalid"})

    def test_sarvam_unchanged(self):
        _, params = self.request('{"op":"low"}', "sarvam")
        self.assertNotIn("response_format", params)
