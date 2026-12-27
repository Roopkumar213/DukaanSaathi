"""Single-model benchmark. Only run with the isolated phase3 JAR."""
from pathlib import Path
import os, sys, json, time, threading, urllib.request as u, urllib.error
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from concurrent.futures import ThreadPoolExecutor
import hashlib, re

root = Path(__file__).resolve().parent
sys.path.insert(0, str(root.parent))
import run
import subprocess
from review import scrub

ids = {"sarvam": "sarvam-105b", "qwen": "qwen3.5-9b", "qwen4a": "qwen3.5-9b"}

# Match the Java planner's wire format. No case IDs, fixture values or answers.
OPS = ("lookup low list replenish comparePrice capacity packs quote change "
       "multiply add subtract divide debtors dues compareDues report compareDays "
       "sale restock repay correct cancel control advice clarify legacy").split()
ITEM = {
    "type": "object", "additionalProperties": False,
    "properties": {"name": {"type": "string"}, "qty": {"type": "number"},
                   "unit": {"type": "string"}},
}
PLAN = {
    "type": "object", "required": ["op"], "additionalProperties": False,
    "properties": {
        "op": {"type": "string", "enum": OPS},
        "items": {"type": "array", "items": ITEM},
        **{k: {"type": "string"} for k in ("customer", "other", "method", "answer")},
        **{k: {"type": "number"} for k in ("count", "price", "amount", "a", "b")},
        **{k: {"type": "integer"} for k in ("daysAgo", "otherDaysAgo")},
        **{k: {"type": "boolean"} for k in ("currency", "selling")},
    },
}


def fresh():
    for i, line in enumerate(
        (root / "fresh.txt").read_text(encoding="utf8").splitlines(), 1
    ):
        category, goal, *versions = line.split("|")
        assert len(versions) == 4
        for lang, script in zip(["en", "te", "hi", "mix"], versions):
            yield dict(
                id=f"new{i:02}-{lang}",
                category=category,
                goal=goal,
                lang=lang,
                turns=script.split("~"),
            )


def completion(messages):
    params = {
        "model": ids[model],
        "messages": messages,
        "max_tokens": int(os.environ.get("KIRANA_SARVAM_BUDGET", "2048")),
        "temperature": 0.1,
    }
    headers = {"Content-Type": "application/json"}
    if model == "sarvam":
        url = "https://api.sarvam.ai/v2/chat/completions"
        headers["api-subscription-key"] = os.environ["SARVAM_API_KEY"]
    else:
        url = "http://127.0.0.1:18938/v1/chat/completions"
        params.update(temperature=0, cache_prompt=True, seed=47, max_tokens=256)
        params["response_format"] = {
            "type": "json_schema",
            "json_schema": {"name": "shop_plan", "strict": True, "schema": PLAN},
        }
        if model == "qwen4a":
            import reasoning
            params.update(reasoning.request(messages))
    for attempt in range(3):
        try:
            with u.urlopen(
                u.Request(
                    url, json.dumps(params, ensure_ascii=False).encode(), headers
                ),
                timeout=400,
            ) as r:
                result = json.load(r)
            msg = result["choices"][0]["message"]
            content = msg.get("content") or ""
            plan = None
            try:
                plan = json.loads(
                    re.sub(r"^\x60{3}(?:json)?|\x60{3}$", "", content.strip())
                )
            except ValueError:
                pass
            if (not isinstance(plan, dict) or not isinstance(plan.get("op"), str)
                    or (model in ("qwen", "qwen4a") and (plan["op"] not in OPS
                        or plan.keys() - PLAN["properties"].keys()))):
                plan = {"op": "invalid"}
            return plan, {
                **({"reasoningUsed": bool(msg.get("reasoning_content")),
                    "arguments": {k:v for k,v in plan.items() if k not in ("answer","op")}}
                   if model == "qwen4a" else {}),
                "providerModel": result.get("model"),
                "operation": plan["op"],
                "attempt": attempt + 1,
                "usage": result.get("usage", {}),
                "finish": result["choices"][0].get("finish_reason"),
            }
        except u.HTTPError as e:
            if e.code not in [429, 500, 502, 503, 504] or attempt == 2:
                raise
            time.sleep(6 * (1 + attempt))
    raise RuntimeError()


class Bridge(BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def do_POST(self):
        if self.path != "/plan" or int(self.headers.get("Content-Length", 0)) > 150000:
            self.send_error(400)
            return
        if self.headers.get("Transfer-Encoding") == "chunked":
            buf = bytearray()
            while True:
                size = int(self.rfile.readline(128).split(b";")[0], 16)
                if size == 0:
                    break
                if size + len(buf) > 150000:
                    self.send_error(400)
                    return
                buf.extend(self.rfile.read(size))
                self.rfile.read(2)
            messages = json.loads(buf)
        else:
            messages = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
        key = json.loads(messages[-1]["content"])["current"]
        started = time.monotonic()
        try:
            plan, info = completion(messages)
        except Exception as exc:
            plan = {"op": "unavailable"}
            info = {"error": getattr(exc, "code", type(exc).__name__)}
        info.update(ms=round(1000 * (time.monotonic() - started)))
        with lock:
            trace.setdefault(key, []).append(info)
        payload = json.dumps(plan).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(payload)))
        self.end_headers()
        self.wfile.write(payload)


def process(case):
    row = run.run(case)
    row["model"] = ids[model]
    row["calls"] = []
    with lock:
        for q in case["turns"]:
            row["calls"].append(
                trace[q].pop(0) if trace.get(q) else {"error": "missing"}
            )
    for x in row["answers"]:
        x["data"] = scrub(x["data"])
    return row


if __name__ == "__main__":
    model = sys.argv[1]
    if model != "sarvam":
        os.environ.update(KIRANA_LOCAL="1", KIRANA_TIMEOUT="450")
        assert ids[model] in [
            m["id"]
            for m in json.load(u.urlopen("http://127.0.0.1:18938/v1/models"))["data"]
        ]
    else:
        assert os.environ.get("SARVAM_API_KEY")
    filename = Path(sys.argv[2])
    trace = {}
    lock = threading.Lock()
    previous = (
        {json.loads(x)["id"] for x in filename.read_text(encoding="utf8").splitlines()}
        if filename.exists()
        else set()
    )
    todo = [
        r
        for r in [*fresh(), *run.cases()]
        if r["id"] not in previous and (len(sys.argv) < 4 or r["id"] in sys.argv[3:])
    ]
    if model == "qwen4a":
        # Run transaction drafts first so integration failures surface early.
        # Each case seeds an independent shop and conversation.
        todo.sort(key=lambda case: case["category"] != "Drafts")
    with ThreadingHTTPServer(("127.0.0.1", 18937), Bridge) as server:
        threading.Thread(target=server.serve_forever, daemon=True).start()
        with ThreadPoolExecutor(3 if model == "sarvam" else 1) as pool, filename.open(
            "a", encoding="utf8"
        ) as f:
            for index, row in enumerate(pool.map(process, todo), 1):
                print(json.dumps(row, ensure_ascii=False), file=f, flush=True)
                if model != "sarvam" and (index % 10 == 0 or index == len(todo)):
                    subprocess.run(
                        [sys.executable, str(root / "report.py")] +
                        (["--phase4a"] if model == "qwen4a" else []), check=False
                    )
                print(
                    row["id"],
                    [c.get("error", c.get("operation")) for c in row["calls"]],
                    flush=True,
                )
                if any(
                    c.get("error") in [400, 401, 402, 403, 404] for c in row["calls"]
                ):
                    break
        server.shutdown()
