"""Audit Phase 5A, including first-pass service failures, independent of HTML generation."""
from collections import Counter
import json, sys
from score import load, stats, tmp, check, tests


def summarize():
    model = "sarvam5b" if "--phase5b" in sys.argv else "sarvam5a"
    current = load(model)
    previous = load("sarvam5a" if model == "sarvam5b" else "sarvam4096")
    assert previous.keys() == tests.keys()
    first = dict(current)
    for path in sorted(tmp.glob(model+"-initial*.jsonl"), reverse=True):
        for line in path.read_text(encoding="utf8").splitlines():
            row = json.loads(line)
            if row["id"] in current and check(row) == "Error":
                first[row["id"]] = dict(row, grade="Error")
    for name, dataset in [("adaptive",current),("first",first),("baseline",previous)]:
        rows = [dataset[k] for k in current]
        print(name, stats(rows))
        for label in ("category", "lang", "set"):
            groups = {}
            for row in rows:
                key = row.get(label,"fresh" if row["id"].startswith("new") else "original")
                groups.setdefault(key, []).append(row)
            print(label, {g: (sum(r["grade"]=="Pass" for r in group),len(group))
                          for g,group in groups.items()})
    calls = [c for r in current.values() for c in r["calls"]]
    print("Attempts", Counter((a["reason"],a.get("finish"),a.get("http"),a.get("io"))
                              for c in calls for a in c.get("attempts",[])))
    print("Pairs (adaptive pass, baseline pass)", Counter(
        (r["grade"]=="Pass",previous[k]["grade"]=="Pass") for k,r in current.items()))
    print("Issues",[(k,r["grade"]) for k,r in current.items()
                    if r["grade"] in ("Review","Error","Wrong draft","Write")])
    for reason in [False,True]:
        elapsed = [a["ms"] for r in current.values() for c,a in zip(r["calls"],r["answers"])
                   if c.get("attempts") and c["attempts"][0]["reason"]==reason]
        if elapsed:
            import statistics
            print("First call reasoning",reason,len(elapsed),statistics.median(elapsed))
    if current.keys()==tests.keys():
        assert len(calls)==288
        assert all(len(r["changes"])==len(r["answers"]) for r in current.values())


if __name__ == "__main__":
    summarize()
