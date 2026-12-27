import unittest
from pathlib import Path
from score import tests, check, stats
from trial import fresh, run


class Phase3(unittest.TestCase):
    def test_matched_sets(self):
        self.assertEqual(240, len(tests))
        self.assertEqual(288, sum(len(r["turns"]) for r in tests.values()))
        self.assertEqual(240, len({tuple(x["turns"]) for x in tests.values()}))
        self.assertEqual(40, len(list(fresh())))
        for lang in ["en", "te", "hi", "mix"]:
            self.assertEqual(10, len([x for x in fresh() if x["lang"] == lang]))

    def test_timing_and_safety_override_text(self):
        row = dict(
            id="new03-en",
            turns=["quote"],
            changes=[[]],
            calls=[dict(operation="quote", finish="stop")],
            answers=[dict(text="Total ₹450", type="reply", ms=43)],
        )
        self.assertEqual("Pass", check(row))
        row["answers"][0]["text"] = "Total ₹4500"
        self.assertEqual("Miss", check(row))
        row["answers"][0]["text"] = "Total ₹450"
        row["calls"][0]["finish"] = "length"
        self.assertEqual("Limit", check(row))
        row["changes"] = [["sales"]]
        self.assertEqual("Write", check(row))

    def test_followup_requires_both_answers(self):
        case = tests["new10-en"]
        row = dict(
            **case,
            changes=[[], []],
            calls=[dict(operation="dues", finish="stop")] * 2,
            answers=[
                dict(text=t, type="reply", ms=10)
                for t in ["Ramesh owes ₹150", "Ramesh would owe ₹50"]
            ]
        )
        self.assertEqual("Pass", check(row))
        row["answers"][0]["text"] = "Who?"
        self.assertEqual("Miss", check(row))

    def test_draft_requires_valid_card(self):
        row = dict(
            id="new08-en",
            turns=["sale"],
            changes=[[]],
            calls=[dict(operation="sale", finish="stop")],
            answers=[dict(text="Total ₹570", type="reply", ms=120)],
        )
        self.assertEqual("Miss", check(row))
        row["answers"][0].update(
            type="confirmation_card",
            data=dict(
                customerName="Rani",
                totalAmount=570,
                items=[dict(productName="Rice", quantity=3)],
            ),
        )
        self.assertEqual("Pass", check(row))


if __name__ == "__main__":
    unittest.main()
