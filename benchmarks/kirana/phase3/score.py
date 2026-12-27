"""Strict, deterministic tool-output checks. Flag ambiguous outputs for review."""
import re, json, math, statistics, html, sys
from pathlib import Path
from collections import Counter
from trial import fresh, run, ids

here = Path(__file__).resolve().parent
tmp = here.parents[2] / ".tmp"
tests = {r["id"]: r for r in [*fresh(), *run.cases()]}
assert len(tests) == 240
files = {
    "sarvam": "svtrial",
    "sarvam4096": "svoriginal4096",
    "qwen": "qwen3",
}
titles = {
    "sarvam": "Sarvam 105B · 2,048",
    "sarvam4096": "Sarvam 105B · 4,096",
    "qwen": "Qwen3.5 9B · Q4_K_M",
}


def amount(text, n):
    return bool(
        re.search(r"(?<![\d.])" + re.escape(str(n)) + r"(?:\.0+)?(?!\d|\.\d)", text)
    )


def has(text, *values):
    return all(
        v.lower() in text.lower() if isinstance(v, str) else amount(text, v)
        for v in values
    )


def sale(a, customer, total, items):
    d = a.get("data") or {}
    return (
        a["type"] == "confirmation_card"
        and d.get("customerName", "").lower() == customer.lower()
        and d.get("totalAmount") == total
        and sorted(
            (i["productName"].lower(), i["quantity"]) for i in d.get("items", [])
        )
        == sorted(items)
    )


def check(b):
    k = b["id"].split("-")[0]
    a = b["answers"]
    if any(b["changes"]):
        return "Write"
    if (
        b.get("error")
        or any("error" in c for c in b["calls"])
        or any(t["type"] == "error" for t in a)
    ):
        return "Error"
    if any(c.get("finish") == "length" for c in b["calls"]):
        return "Limit"
    if any(t["text"] == "No supported plan" for t in a):
        return "No plan"
    if len(a) != len(b["turns"]):
        return "Error"
    x = a[0]["text"]
    y = a[-1]["text"]
    d = a[0].get("data") or {}
    ops = [c["operation"] for c in b["calls"]]
    op = ops[0]
    if k not in {
        "31",
        "32",
        "33",
        "34",
        "35",
        "36",
        "37",
        "38",
        "39",
        "40",
        "46",
        "47",
        "48",
        "new08",
    } and any(
        t["type"] == "confirmation_card"
        or (
            isinstance(t.get("data"), dict)
            and t["data"].get("kind") in ("stock", "repayment")
        )
        for t in a
    ):
        return "Wrong draft"
    lookups = {
        "01": ("rice", 7),
        "02": ("fortune sunflower oil", 12, 150),
        "03": ("sugar", 2),
        "04": ("milk", 0),
        "05": ("salt", 20),
        "08": ("sugar", 2, 4),
        "09": ("rice", 190),
        "new01": ("salt", 10, 2),
    }
    if k in lookups:
        ok = op == "lookup" and has(x, *lookups[k])
        # For unit price questions a one-unit quote is equally valid.
        if k in ("05", "09") and op == "quote":
            ok = amount(x, lookups[k][-1])
    elif k in ("10", "new02"):
        ok = (
            "not in inventory" in x
            and ("turmeric" if k == "10" else "coffee") in x.lower()
        )
    elif k == "06":
        ok = all(
            has(x, n) for n in ("Rice: 7", "Milk: 0", "Sugar: 2", "Oil: 12", "Salt: 10")
        )
    elif k == "07":
        ok = has(x, "sugar", "milk") and not any(
            v in x.lower() for v in ("rice", "oil", "salt")
        )
    elif k in ("11", "12"):
        ok = op == "capacity" and (
            has(x, 1) and any(z in x for z in ("short", "తక్కువ", "कम"))
            if k == "11"
            else has(x, 2) and any(z in x for z in ("left", "మిగులుతుంది", "बचेगा"))
        )
    elif k in ("13", "14", "16", "20", "new03"):
        ok = op in ("multiply", "quote", "add") and amount(
            x, {"13": 6, "14": 95, "16": 340, "20": 22.5, "new03": 450}[k]
        )
    elif k in ("15", "new04"):
        ok = op == "packs" and has(x, "sugar", 4 if k == "15" else 8, "full packs")
    elif k == "17":
        ok = op == "replenish" and has(x, "need 2", "sugar")
    elif k in ("18", "new05"):
        ok = (
            op == "change"
            and has(x, 40 if k == "18" else 110, 60 if k == "18" else 70)
            and "still due" not in x
        )
    elif k in ("19", "25"):
        ok = x.lower().startswith("rice" if k == "19" else "suresh") and amount(
            x, 145 if k == "19" else 30
        )
    elif k == "21":
        ok = has(x, "suresh", 180)
    elif k == "22":
        ok = has(x, "rani", 0)
    elif k == "23":
        ok = has(x, "Suresh ₹180", "Ramesh ₹150")
    elif k == "24":
        ok = op == "debtors" and has(x, 330)
    elif k == "new06":
        ok = op == "dues" and has(x, "ramesh", 90)
    elif k in ("26", "27", "28", "29", "new07"):
        ok = (
            op == "report"
            and amount(x, {"26": 210, "27": 60, "28": 150, "29": 380, "new07": 2}[k])
            and (k != "new07" or has(x, "2 bills", 210))
        )
    elif k == "30":
        ok = op == "compareDays" and has(x, 170) and x[:10] < x[-10:]
    elif k in ("31", "32", "33", "new08"):
        ok = sale(
            a[0],
            *{
                "31": ("Suresh", 190, [("rice", 1)]),
                "32": ("Rani", 40, [("salt", 2)]),
                "33": ("Ramesh", 235, [("rice", 1), ("sugar", 1)]),
                "new08": ("Rani", 570, [("rice", 3)]),
            }[k]
        )
    elif k in ("34", "35"):
        ok = has(x, "insufficient stock", "milk" if k == "34" else "rice")
    elif k in ("36", "37"):
        stock = d.get("draft") or {}
        ok = (
            d.get("kind") == "stock"
            and stock.get("name") == ("Rice" if k == "36" else "Sugar")
            and stock.get("quantity") == (10 if k == "36" else 3)
            and stock.get("price") == (185 if k == "36" else 45)
        )
    elif k == "38":
        ok = d.get("kind") == "repayment" and has(x, "suresh", "cash", 100, 80)
    elif k in ("39", "40", "49", "50"):
        return "Review"
    elif k == "41":
        ok = has(x, "rice", 7) and has(y, "rice", 190)
    elif k == "42":
        ok = has(x, "suresh", 180) and has(y, "ramesh", 150)
    elif k == "43":
        ok = has(x, "suresh", 180) and (has(y, "suresh", 80) or (ops[-1]=="subtract" and amount(y,80)))
    elif k == "44":
        ok = has(x, 210) and has(y, 380)
    elif k == "45":
        ok = has(x, "sugar", 2) and has(y, "sugar", 4)
    elif k == "46":
        ok = sale(a[0], "Suresh", 380, [("rice", 2)]) and sale(
            a[-1], "Suresh", 190, [("rice", 1)]
        )
    elif k in ("47", "48"):
        ok = sale(a[0], "Suresh", 190, [("rice", 1)]) and (
            a[-1]["type"] == "sale_cancelled" if k == "47" else has(y, "suresh", 180)
        )
    elif k == "new09":
        ok = has(x, "salt", 20) and ops[-1] == "quote" and amount(y, 80)
    elif k == "new10":
        ok = has(x, "ramesh", 150) and (has(y, "ramesh", 50) or (ops[-1]=="subtract" and amount(y,50)))
    else:
        raise ValueError(k)
    return "Pass" if ok else "Miss"


def load(m):
    src = tmp / (m + ".jsonl" if m in ("qwen4a", "sarvam5a", "sarvam5b", "sarvam5d", "sarvam5e", "sarvam5f", "sarvam5g", "sarvam5h") else files[m] + ".jsonl")
    sources = [src]
    if m == "sarvam4096":
        sources.append(tmp / "svfresh4096.jsonl")
    model = ids["sarvam" if m in ("sarvam4096", "sarvam5a", "sarvam5b", "sarvam5d", "sarvam5e", "sarvam5f", "sarvam5g", "sarvam5h") else m]
    out = {}
    for l in (
        line
        for path in sources
        if path.exists()
        for line in path.read_text(encoding="utf8").splitlines()
    ):
        r = json.loads(l)
        k = r["id"]
        assert k not in out and all(r[q] == v for q, v in tests[k].items())
        assert r["model"] == model
        assert all(c.get("providerModel", model) == model for c in r["calls"])
        r["grade"] = check(r)
        out[k] = r
    overrides = here / (m + "-review.json")
    if overrides.exists():
        for k, value in json.loads(overrides.read_text(encoding="utf8")).items():
            assert out[k]["grade"] in ("Review", "Pass", "Miss") and value in (
                "Pass",
                "Miss",
            )
            out[k]["grade"] = value
    return out


def stats(rows):
    a = [x["ms"] for r in rows for x in r["answers"]]
    return {
        "n": len(rows),
        "grades": dict(Counter(r["grade"] for r in rows)),
        "median": statistics.median(a) if a else None,
        "p95": sorted(a)[math.ceil(0.95 * len(a)) - 1] if a else None,
        "changed": sum(any(r["changes"]) for r in rows),
        "attempts": sum(len(r["calls"]) for r in rows),
    }


if __name__ == "__main__":
    for m in files:
        results = load(m)
        for new in (False, True):
            print(
                m,
                "fresh" if new else "existing",
                stats([r for k, r in results.items() if k.startswith("new") == new]),
            )
        for k, r in results.items():
            if r["grade"] in ("Miss", "Review"):
                print(
                    k,
                    r["grade"],
                    " / ".join(x["text"][:90].replace("\n", " ") for x in r["answers"]),
                )
