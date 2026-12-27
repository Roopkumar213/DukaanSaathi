import os, sys, subprocess, secrets, tempfile, time, urllib.request
from pathlib import Path
from pymongo import MongoClient
import socket

for port in (18936, 27936):
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", port))
workspace = tempfile.TemporaryDirectory(prefix="kirana-")
tmp = Path(workspace.name)
print(tmp, flush=True)
procs = []


def launch(cmd, name, env=None):
    p = subprocess.Popen(
        cmd,
        env=env,
        cwd=tmp,
        stdout=open(tmp / name, "wb"),
        stderr=subprocess.STDOUT,
        creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0),
    )
    procs.append(p)
    return p


try:
    m = launch(
        [
            str(Path(sys.argv[1]).resolve()),
            "--bind_ip",
            "127.0.0.1",
            "--port",
            "27936",
            "--dbpath",
            str(tmp),
            "--replSet",
            "bench",
            "--oplogSize",
            "64",
            "--wiredTigerCacheSizeGB",
            "0.25",
        ],
        "mongo.log",
    )
    db = MongoClient(
        "mongodb://127.0.0.1:27936/?directConnection=true",
        serverSelectionTimeoutMS=12000,
    )
    db.admin.command(
        "replSetInitiate",
        {"_id": "bench", "members": [{"_id": 0, "host": "127.0.0.1:27936"}]},
    )
    while not db.admin.command("hello")["isWritablePrimary"]:
        time.sleep(0.3)
    env = {
        k: v
        for k, v in os.environ.items()
        if k.upper()
        in [
            "SYSTEMROOT",
            "PATH",
            "TEMP",
            "TMP",
            "JAVA_HOME",
            "GROQ_API_KEY",
            "SARVAM_API_KEY",
            "SARVAM_MODEL", "LOCAL_ASR_ENABLED", "KIRANA_FORCE_LOCAL",
            "USERPROFILE",
        ]
    }
    if os.environ.get("KIRANA_PHASE5") == "1":
        env.pop("GROQ_API_KEY", None)
        env["SARVAM_MODEL"] = "sarvam-105b"
        assert env.get("SARVAM_API_KEY")
    elif os.environ.get("KIRANA_PLAN_ONLY") == "1":
        for name in ("SARVAM_API_KEY","GROQ_API_KEY","SARVAM_MODEL"):
            env.pop(name,None)
    else:
        assert env.get("GROQ_API_KEY") and env.get("SARVAM_API_KEY")
    env.update(
        PORT="18936",
        SPRING_DATA_MONGODB_URI="mongodb://127.0.0.1:27936/kirana_bench?replicaSet=bench",
        JWT_SECRET=secrets.token_hex(48),
    )
    # The Windows javapath launcher can leave a JVM holding the test port.
    java = "java"
    if os.name == "nt":
        settings = subprocess.check_output(
            ["java", "-XshowSettings:properties", "-version"],
            stderr=subprocess.STDOUT, text=True, errors="replace",
            creationflags=subprocess.CREATE_NO_WINDOW,
        )
        home = next(line.split("=", 1)[1].strip() for line in settings.splitlines()
                    if line.strip().startswith("java.home ="))
        java = str(Path(home) / "bin" / "java.exe")
    j = launch(
        [
            java,
            *(
                [
                    "-Djavax.net.ssl.trustStoreType=Windows-ROOT",
                    "-Djavax.net.ssl.trustStore=NONE",
                    "-Djava.net.preferIPv4Stack=true",
                ]
                if os.name == "nt"
                else []
            ),
            "-Xmx384m",
            "-Duser.timezone=Asia/Kolkata",
            "-Dserver.address=127.0.0.1",
            "-jar",
            str(Path(sys.argv[2]).resolve()),
        ],
        "server.log",
        env,
    )
    for i in range(60):
        if j.poll() != None:
            raise RuntimeError("Backend stopped")
        try:
            urllib.request.urlopen("http://127.0.0.1:18936/api/health").read()
            break
        except OSError:
            time.sleep(1)
    else:
        raise RuntimeError("Backend not ready")
    print("ready", flush=True)
    for _ in range(int(os.environ.get("KIRANA_SERVER_SECONDS","3600"))):
        if (tmp / "stop").exists() or j.poll() != None:
            break
        time.sleep(1)
finally:
    for p in reversed(procs):
        p.terminate()
        p.wait()
    workspace.cleanup()
