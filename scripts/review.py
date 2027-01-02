"""Run only against a new temporary loopback Mongo replica. Requires pymongo, JDK 21 and Maven."""
import os, sys, subprocess, tempfile, time, shutil

from pathlib import Path
from pymongo import MongoClient
import socket

os.chdir(Path(__file__).resolve().parents[1])
mongod = shutil.which(os.getenv("MONGOD", "mongod"))
maven = shutil.which(os.getenv("MAVEN", "mvn"))
if not mongod or not maven:
    sys.exit("Set MONGOD and MAVEN to the absolute paths of mongod and mvn.")
for port in (27942,):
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
            mongod,
            "--bind_ip",
            "127.0.0.1",
            "--port",
            "27942",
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
        "mongodb://127.0.0.1:27942/?directConnection=true",
        serverSelectionTimeoutMS=60000,
    )
    if db.admin.command("serverStatus")["pid"] != m.pid:
        sys.exit("Refusing to initialize an unrelated server")
    db.admin.command(
        "replSetInitiate",
        {"_id": "bench", "members": [{"_id": 0, "host": "127.0.0.1:27942"}]},
    )
    deadline=time.monotonic()+45
    while not db.admin.command("hello")["isWritablePrimary"]:
        if time.monotonic()>deadline: sys.exit("Mongo election timeout")
        time.sleep(0.3)
    db.close()

    env = {k:v for k,v in os.environ.items() if not k.upper().startswith(
        ("SPRING_", "JWT_", "SARVAM", "GEMINI", "GROQ", "MONGO", "OPENROUTER", "AI_", "AWS_"))}
    env.update(TEST_MONGODB_URI="mongodb://127.0.0.1:27942/dukaansaathi_test?replicaSet=bench",
               MAVEN_OPTS="-XX:ActiveProcessorCount=2")
    goals = ["verify"] if "--all" in sys.argv else ["-Dtest=ReviewDemoTest", "test"]
    sys.exit(subprocess.call([maven, "-DargLine=-XX:ActiveProcessorCount=2", *goals],
                             cwd="backend", env=env))
finally:
    for p in reversed(procs):
        p.terminate()
        p.wait()
    workspace.cleanup()
