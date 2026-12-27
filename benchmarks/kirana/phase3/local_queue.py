"""Resume and verify local model downloads. Run only one CPU model at a time."""
import subprocess, time, os, sys, json, hashlib, urllib.request, shutil
from pathlib import Path
import psutil

here = Path(__file__).resolve().parent
project = here.parents[2]
cache = Path(os.environ["LOCALAPPDATA"]) / "DukaanSaathiBench"
tmp = project / ".tmp"
flags = subprocess.CREATE_NO_WINDOW
models = [
    (
        "qwen",
        "Qwen3.5-9B-Q4_K_M",
        "03b74727a860a56338e042c4420bb3f04b2fec5734175f4cb9fa853daf52b7e8",
        "qwen3.5-9b",
    ),
]


def digest(p):
    h = hashlib.sha256()
    with p.open("rb") as f:
        while buf := f.read(16 * 1024**2):
            h.update(buf)
    return h.hexdigest()


def active(*names):
    for p in psutil.process_iter(["name", "cmdline", "pid"]):
        if p.info["pid"] == os.getpid() or p.info["name"] != "python.exe":
            continue
        if any(Path(x).name in names for x in (p.info["cmdline"] or [])[1:]):
            return True
    return False


def launch(args, log, pipe=False):
    with (tmp / log).open("ab") as f:
        return subprocess.Popen(
            list(map(str, args)),
            creationflags=flags,
            cwd=project,
            stdout=subprocess.PIPE if pipe else f,
            stderr=f,
            text=pipe,
            env=env,
        )


def wait_model(path):
    while not path.is_file():
        if not active("fetch_p3.py", "download.py"):
            print("Resuming local downloads", flush=True)
            launch([sys.executable, here / "download.py"], "p3download.log")
        time.sleep(60)


def trial(model, weights, alias):
    out = tmp / ("qwen4a.jsonl" if model == "qwen4a" else model + "3.jsonl")
    if out.exists() and len(out.read_text(encoding="utf8").splitlines()) == 240:
        return
    while active("trial.py") or any(
        c.laddr.port == 18936 and c.status == "LISTEN"
        for c in psutil.net_connections(kind="tcp")
    ):
        time.sleep(30)
    print("Starting", model, flush=True)
    llama = launch(
        [
            cache / "llama/llama-server.exe",
            "--model",
            weights,
            "--alias",
            alias,
            "--host",
            "127.0.0.1",
            "--port",
            "18938",
            "--ctx-size",
            "4096",
            "--threads",
            "6",
            "--parallel",
            "1",
            "--cache-ram",
            "0",
            "--jinja",
            *(["--reasoning", "on", "--reasoning-format", "deepseek",
               "--reasoning-budget", "128"] if model == "qwen4a"
              else ["--reasoning", "off"]),
            "--no-warmup",
            "--no-webui",
        ],
        model + "-server.log",
    )
    app = None
    workspace = None
    try:
        for _ in range(180):
            if llama.poll() is not None:
                raise RuntimeError("llama-server failed")
            try:
                if (
                    urllib.request.urlopen(
                        "http://127.0.0.1:18938/health", timeout=5
                    ).status
                    == 200
                ):
                    break
            except OSError:
                time.sleep(2)
        else:
            raise TimeoutError("model loading")
        app = launch(
            [
                sys.executable,
                here.parent / "start.py",
                next((tmp / "mongo").rglob("mongod.exe")),
                next((tmp / "p3app/target").glob("*.jar")),
            ],
            "p3start.log",
            True,
        )
        workspace = Path(app.stdout.readline().strip())
        if app.stdout.readline().strip() != "ready":
            raise RuntimeError("isolated backend unavailable")
        print("Testing", model, flush=True)
        test = launch(
            [sys.executable, here / "trial.py", model, out], model + "-trial.log"
        )
        if test.wait() != 0 or len(out.read_text(encoding="utf8").splitlines()) != 240:
            raise RuntimeError("incomplete trial")
        print("Finished", model, flush=True)
    finally:
        if (
            app
            and app.poll() is None
            and workspace
            and workspace.name.startswith("kirana-")
        ):
            (workspace / "stop").touch()
            app.wait(timeout=60)
        llama.terminate()
        llama.wait(timeout=30)


if __name__ == "__main__":
    env = {
        k: v
        for k, v in os.environ.items()
        if not any(
            x in k.upper() for x in ("KEY", "TOKEN", "SECRET", "PASSWORD", "MONGODB")
        )
    }
    env.update(KIRANA_PLAN_ONLY="1", KIRANA_SERVER_SECONDS="86400", PYTHONUTF8="1")
    if active("local_queue.py"):
        raise SystemExit("Queue already active")
    print("Queue active", time.ctime(), flush=True)
    for m, filename, sha, alias in models:
        weights = cache / (filename + ".gguf")
        wait_model(weights)
        if digest(weights) != sha:
            raise RuntimeError("Invalid model checksum")
        trial("qwen4a" if "--phase4a" in sys.argv else m, weights, alias)
    print("Local queue complete", flush=True)
