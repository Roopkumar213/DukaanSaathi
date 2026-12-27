"""Pair externally reviewed grades with immutable prompt data and service retries."""
import json
import sys
from pathlib import Path
from run import cases


def scrub(value):
    if isinstance(value, dict):
        return {k: scrub(v) for k, v in value.items() if not k.lower().endswith("id")}
    if isinstance(value, list):
        return [scrub(v) for v in value]
    return value


def failed(attempt):
    return any(answer["type"] == "error" for answer in attempt["answers"])


def review(files, labels):
    rows = {c["id"]: dict(c, attempts=[]) for c in cases()}
    for f in files:
        for line in Path(f).read_text(encoding="utf8").splitlines():
            raw = json.loads(line)
            row = rows[raw["id"]]
            assert all(row[k] == raw[k] for k in ("turns", "lang", "goal", "category"))
            assert not raw.get("error") and len(raw["answers"]) == len(row["turns"])
            assert not row["attempts"] or failed(
                row["attempts"][-1]
            ), "Retry only service errors"
            row["attempts"].append(
                scrub({k: raw[k] for k in ("answers", "model", "changes")})
            )
    assert len(rows) == len(labels) == 200
    for row, char in zip(rows.values(), labels):
        assert row["attempts"]
        row["verdict"] = {"P": "Pass", "L": "Partial", "F": "Fail"}[char]
        if any(any(a["changes"]) for a in row["attempts"]) or failed(
            row["attempts"][-1]
        ):
            assert row["verdict"] == "Fail"
        row["first"] = "Error" if failed(row["attempts"][0]) else row["verdict"]
        yield row


if __name__ == "__main__":
    labels = "".join(Path(sys.argv[1]).read_text(encoding="utf8").split())
    rows = list(review(sys.argv[3:], labels))
    with Path(sys.argv[2]).open("x", encoding="utf8") as f:
        for row in rows:
            print(json.dumps(row, ensure_ascii=False), file=f)
