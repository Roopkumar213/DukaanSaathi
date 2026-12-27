"""Run only against the isolated localhost shop created by start.py."""
from pathlib import Path
from concurrent.futures import ThreadPoolExecutor
import os
from datetime import datetime, timedelta, timezone
import json, sys, time, urllib.request, secrets, hashlib
from bson import Decimal128


def D(n):
    return Decimal128(str(n))


from pymongo import MongoClient
from websockets.sync.client import connect

BASE = Path(__file__).parent
db = MongoClient(
    "mongodb://127.0.0.1:27936/kirana_bench?replicaSet=bench",
    serverSelectionTimeoutMS=3000,
).kirana_bench
IST = timezone(timedelta(hours=5, minutes=30))
products = [
    ("Rice", 7, "kg", 190, 5),
    ("Fortune Sunflower Oil", 12, "litre", 150, 3),
    ("Sugar", 2, "kg", 45, 4),
    ("Milk", 0, "packet", 30, 3),
    ("Salt", 10, "packet", 20, 2),
]


def seed():
    data = dict(
        email=secrets.token_hex(10) + "@example.org",
        password=secrets.token_hex(12),
        fullName="Test Merchant",
        shopName="Benchmark Kirana",
    )
    req = urllib.request.Request(
        "http://127.0.0.1:18936/api/auth/register",
        json.dumps(data).encode(),
        {"Content-Type": "application/json"},
    )
    with urllib.request.urlopen(req, timeout=15) as r:
        auth = json.load(r)
    shop = auth["shopId"]
    now = datetime.now(IST)

    def add(collection, **row):
        return str(
            db[collection]
            .insert_one(dict(shopId=shop, createdAt=now, updatedAt=now) | row)
            .inserted_id
        )

    ids = {
        n: add(
            "products",
            name=n,
            quantity=D(q),
            unit=u,
            price=D(p),
            minStock=D(m),
            category="General",
        )
        for n, q, u, p, m in products
    }
    for name, balance in [("Suresh", 180), ("Rani", 0), ("Ramesh", 150)]:
        customer = add("customers", name=name, balance=D(balance), creditLimit=D(5000))
        i, q, paid, mode, days = {
            "Suresh": (0, 2, 200, "SPLIT", 1),
            "Rani": (4, 3, 60, "CASH", 0),
            "Ramesh": (1, 1, 0, "KHATA", 0),
        }[name]
        n, _, u, p, _ = products[i]
        ts = now - timedelta(days=days)
        sale = add(
            "sales",
            customerId=customer,
            customerName=name,
            totalAmount=D(q * p),
            receivedAmount=D(paid),
            outstandingAmount=D(balance),
            status="PAID" if not balance else "PARTIAL" if paid else "CREDIT",
            paymentMode=mode,
            createdAt=ts,
            items=[
                dict(
                    id=secrets.token_hex(8),
                    productId=ids[n],
                    productName=n,
                    unit=u,
                    quantity=D(q),
                    unitPrice=D(p),
                    totalPrice=D(p * q),
                )
            ],
        )
        if balance:
            add(
                "khata_transactions",
                customerId=customer,
                saleId=sale,
                type="SALE",
                amount=D(balance),
                balanceAfter=D(balance),
                createdAt=ts,
            )
    return shop, auth["token"]


def snapshot(shop):
    return {
        n: hashlib.sha256(
            repr(list(db[n].find({"shopId": shop}).sort("_id"))).encode()
        ).hexdigest()
        for n in (
            "products",
            "customers",
            "sales",
            "khata_transactions",
            "payments",
            "inventory_transactions",
        )
    }


def run(case):
    time.sleep(1.6)
    result = dict(case, answers=[], changes=[])
    shop, token = seed()
    before = snapshot(shop)
    try:
        with connect(
            "ws://127.0.0.1:18936/ws/voice-assistant?token=" + token,
            proxy=None,
            # The isolated server processes a turn synchronously. Slow CPU
            # inference can delay pong frames. Keep the finite recv deadline.
            ping_interval=None if os.environ.get("KIRANA_LOCAL") == "1" else 20,
            open_timeout=10,
        ) as ws:
            ready = json.loads(ws.recv(timeout=15))
            assert ready["type"] == "session_ready"
            result["model"] = ready["model"]
            for text in case["turns"]:
                if result["answers"] and not os.environ.get("KIRANA_LOCAL"):
                    time.sleep(1.6)
                t = time.monotonic()
                ws.send(
                    json.dumps(
                        dict(
                            type="text_query",
                            language=case["lang"] if case["lang"] != "mix" else "en",
                            text=text,
                        )
                    )
                )
                while True:
                    a = json.loads(ws.recv(timeout=int(os.environ.get("KIRANA_TIMEOUT","65"))))
                    if a["type"] not in ("state", "transcript", "audio_out"):
                        break
                result["answers"].append(
                    dict(
                        type=a["type"],
                        text=a.get("spokenReply") or a.get("message", ""),
                        ms=round((time.monotonic() - t) * 1000),
                        data=a.get("data"),
                    )
                )
                after = snapshot(shop)
                result["changes"].append([n for n in before if before[n] != after[n]])
                before = after
    except Exception as e:
        result["error"] = type(e).__name__
    return result


def cases():
    for i, line in enumerate(
        (BASE / "tasks.txt").read_text(encoding="utf8").splitlines(), 1
    ):
        category, goal, *versions = line.split("|")
        assert len(versions) == 4 and all(versions)
        for lang, script in zip(["en", "te", "hi", "mix"], versions):
            yield dict(
                id=f"{i:02}-{lang}",
                category=category,
                goal=goal,
                lang=lang,
                turns=script.split("~"),
            )


if __name__ == "__main__":
    path = Path(sys.argv[1])
    if path.resolve() in {
        (BASE / name).resolve() for name in ("baseline.jsonl", "phase2.jsonl")
    }:
        raise ValueError("Use a fresh output filename")
    done = (
        {json.loads(x)["id"] for x in path.read_text(encoding="utf8").splitlines()}
        if path.exists()
        else set()
    )
    todo = [
        c
        for c in cases()
        if c["id"] not in done and (len(sys.argv) < 3 or c["id"] in sys.argv[2:])
    ]
    workers = int(os.environ.get("KIRANA_WORKERS", "1"))
    if not 1 <= workers <= 4:
        raise ValueError("Choose 1 to 4 workers")
    with ThreadPoolExecutor(workers) as pool, path.open("a", encoding="utf8") as out:
        for r in pool.map(run, todo):
            print(json.dumps(r, ensure_ascii=False), file=out, flush=True)
            print(
                r["id"], r.get("error", [x["type"] for x in r["answers"]]), flush=True
            )
