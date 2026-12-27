"""Run the real Sarvam planner on isolated fixtures. Resume by immutable scenario ID."""
import json, os, re, sys, threading, subprocess, time
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
import score
from trial import run, scrub

here, tmp = score.here, score.tmp
phase5h = "--phase5h" in sys.argv
phase5g = phase5h or "--phase5g" in sys.argv
phase5f = "--phase5f" in sys.argv or phase5g
phase5e = "--phase5e" in sys.argv or phase5f
fresh = "--fresh" in sys.argv
phase5d = "--phase5d" in sys.argv
phase5c = "--phase5c" in sys.argv
phase5b = "--phase5b" in sys.argv or phase5c
if fresh:
    assert phase5d or phase5e
    from holdout import cases, status
    score.tests = cases({**score.tests, **cases(score.tests)}, "5e")
    score.check = status
elif phase5c:
    from holdout import cases, status
    score.tests = cases(score.tests)
    score.check = status
dest = tmp / ("sarvam5c.jsonl" if phase5c else "sarvam5b.jsonl" if phase5b else "sarvam5a.jsonl")
if phase5d: dest = tmp / ("sarvam5d-fresh.jsonl" if fresh else "sarvam5d-extra.jsonl" if phase5c else "sarvam5d.jsonl")
if phase5e: dest = tmp / ("sarvam5e-fresh.jsonl" if fresh else "sarvam5e-extra.jsonl" if phase5c else "sarvam5e.jsonl")
if phase5f: dest=dest.with_name(dest.name.replace("sarvam5e","sarvam5f"))
if phase5g: dest=dest.with_name(dest.name.replace("sarvam5f","sarvam5g"))
if phase5h: dest=dest.with_name(dest.name.replace("sarvam5g","sarvam5h"))
locks = {t: threading.Lock() for r in score.tests.values() for t in r["turns"]}
trace_lock = threading.Lock()
events = {}


def one(case):
    # Repeated prompts may appear in separate scenarios; do not overlap them.
    from contextlib import ExitStack
    with ExitStack() as stack:
        for t in sorted(set(case["turns"])):
            stack.enter_context(locks[t])
        # A sleeping machine may interrupt registration before a turn is sent.
        for attempt in range(3):
            try:
                row = run.run(case)
                break
            except (TimeoutError, ConnectionError):
                if attempt == 2:
                    raise
                time.sleep(3)
        assert row.get("model") == "sarvam-105b", row.get("error")
        for answer in row["answers"]:
            answer["data"] = scrub(answer["data"])
        with trace_lock:
            if trace.exists():
                with trace.open(encoding="utf8") as f:
                    f.seek(one.offset)
                    for line in f:
                        item = json.loads(line)
                        events.setdefault(item.pop("current"), []).append(item)
                    one.offset = f.tell()
            row["calls"] = []
            for t in case["turns"]:
                info = events[t].pop(0) if events.get(t) else {"error":"missing"}
                if info.get("operation") == "unavailable":
                    info["error"] = "unavailable"
                if info.get("attempts"):
                    info["finish"] = info["attempts"][-1].get("finish")
                row["calls"].append(info)
        return row


def batch(cases, f, workers):
    with ThreadPoolExecutor(workers) as pool:
        for r in pool.map(one, cases):
            print(json.dumps(r, ensure_ascii=False), file=f, flush=True)
            print(r["id"], score.check(r), [c.get("operation") for c in r["calls"]], flush=True)
            if any(a.get("http")==429 for c in r["calls"] for a in c.get("attempts",[])):
                time.sleep(12)


if __name__ == "__main__":
    done = {json.loads(l)["id"] for l in dest.read_text(encoding="utf8").splitlines()} if dest.exists() else set()
    todo = [v for k,v in score.tests.items() if k not in done]
    if not todo:
        sys.exit()
    env = {k:v for k,v in os.environ.items() if not any(x in k.upper() for x in ("KEY","SECRET","PASSWORD","TOKEN","MONGODB"))}
    key = os.environ.get("SARVAM_API_KEY") or re.findall(r"(?m)^SARVAM_API_KEY=(.+)", (tmp.parent/".env").read_text(encoding="utf-8-sig"))[-1].strip().strip(chr(34)+chr(39))
    env.update(SARVAM_API_KEY=key, KIRANA_PHASE5="1", KIRANA_SERVER_SECONDS="7200")
    os.environ.update(KIRANA_TIMEOUT="90", KIRANA_LOCAL="1")
    app = subprocess.Popen([sys.executable,here.parent/"start.py",next((tmp/"mongo").rglob("mongod.exe")),
                            next((tmp/("p5h/target" if phase5h else "p5grelease/target" if phase5g else "p5frelease/target" if phase5f else "p5erelease/target" if phase5e else "p5dverified/target" if phase5d else "p5brelease/target" if phase5b else "p5final/target")).glob("*.jar"))],stdout=subprocess.PIPE,text=True,env=env)
    workspace = Path(app.stdout.readline().strip())
    try:
        assert app.stdout.readline().strip() == "ready"
        trace = workspace/"turns.jsonl"
        one.offset = 0
        with dest.open("a",encoding="utf8") as f:
            if todo:
                batch(todo[:1],f,1)
                if score.check(json.loads(dest.read_text(encoding="utf8").splitlines()[-1])) == "Error":
                    raise RuntimeError("First request failed; paused to diagnose")
                todo = todo[1:]
            for i in range(0,len(todo),9):
                batch(todo[i:i+9],f,3)
                last = [json.loads(l) for l in dest.read_text(encoding="utf8").splitlines()[-6:]]
                if all(score.check(r)=="Error" for r in last):
                    raise RuntimeError("Repeated service errors")
    finally:
        if workspace.name.startswith("kirana-") and workspace.exists():
            (workspace/"stop").touch()
        app.wait(timeout=60)
