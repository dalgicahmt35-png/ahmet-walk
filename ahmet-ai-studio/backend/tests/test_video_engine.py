import unittest
from pathlib import Path

from video_engine import ComfyUIClient


class WorkflowPreparationTests(unittest.TestCase):
    def setUp(self):
        self.client = ComfyUIClient(
            "http://127.0.0.1:8188",
            {"human": Path("human.json"), "object": Path("object.json")},
        )

    def test_tokens_are_replaced_and_numeric_types_are_preserved(self):
        workflow = {
            "1": {"class_type": "LoadImage", "inputs": {"image": "__IMAGE__"}},
            "2": {
                "class_type": "TextEncode",
                "inputs": {
                    "text": "__PROMPT__",
                    "seed": "__SEED__",
                    "frames": "__FRAMES__",
                    "width": "__WIDTH__",
                    "height": "__HEIGHT__",
                },
            },
        }
        result = self.client.prepare_workflow(
            workflow, "upload.png", "A person walks", 5, "9:16"
        )
        self.assertEqual(result["1"]["inputs"]["image"], "upload.png")
        self.assertEqual(result["2"]["inputs"]["text"], "A person walks")
        self.assertIsInstance(result["2"]["inputs"]["seed"], int)
        self.assertEqual(result["2"]["inputs"]["frames"], 121)
        self.assertEqual(result["2"]["inputs"]["width"], 480)
        self.assertEqual(result["2"]["inputs"]["height"], 832)

    def test_missing_placeholder_is_rejected(self):
        workflow = {"1": {"inputs": {"text": "__UNSUPPORTED__"}}}
        result = self.client.prepare_workflow(
            workflow, "upload.png", "motion", 5, "16:9"
        )
        self.assertIn("__UNSUPPORTED__", str(result))


if __name__ == "__main__":
    unittest.main()
