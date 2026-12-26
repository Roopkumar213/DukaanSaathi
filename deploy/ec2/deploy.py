#!/usr/bin/python3 -I
"""Root-owned EC2 installer invoked by the restricted Systems Manager document."""
import fcntl
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import time
from urllib.request import urlopen
from zipfile import ZipFile

import boto3
from botocore.config import Config

ROOT = Path("/opt/dukaansaathi")


def restart():
    subprocess.run(["systemctl", "reset-failed", "dukaansaathi"], check=False)
    subprocess.run(["systemctl", "restart", "dukaansaathi"], check=True, timeout=40)
    deadline = time.monotonic() + 75
    while time.monotonic() < deadline:
        try:
            with urlopen("http://127.0.0.1:8080/api/health", timeout=2) as response:
                if json.load(response).get("status") == "UP":
                    return
        except (OSError, ValueError):
            pass
        time.sleep(2)
    raise RuntimeError("Backend failed readiness check")


def install(sha, digest, s3, bucket):
    if not re.fullmatch("[0-9a-f]{40}", sha) or not re.fullmatch("[0-9a-f]{64}", digest):
        raise ValueError("Invalid release identifiers")
    live = ROOT / "backend.jar"
    previous = ROOT / "backend.previous.jar"
    stage = ROOT / "backend.new"
    marker = ROOT / "release.new"
    with (ROOT / "deploy.lock").open("a") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        try:
            obj = s3.get_object(Bucket=bucket, Key=f"backend/{sha}/{digest}.jar")
            checksum = hashlib.sha256()
            with stage.open("wb") as out, obj["Body"] as body:
                while chunk := body.read(1024 * 1024):
                    checksum.update(chunk)
                    out.write(chunk)
            if checksum.hexdigest() != digest:
                raise ValueError("JAR checksum mismatch")
            with ZipFile(stage) as jar:
                jar.getinfo("META-INF/MANIFEST.MF")
            stage.chmod(0o644)
            marker.write_text(f"{sha} {digest}\n")
            previous.unlink(missing_ok=True)
            os.link(live, previous)
            os.replace(stage, live)
            try:
                restart()
                os.replace(marker, ROOT / "release")
            except Exception:
                os.replace(previous, live)
                restart()
                print("Previous backend restored and healthy", flush=True)
                raise
            print(f"Healthy release {sha}")
        finally:
            stage.unlink(missing_ok=True)
            marker.unlink(missing_ok=True)


if __name__ == "__main__":
    client = boto3.client("s3", region_name="ap-south-2", config=Config(
        connect_timeout=5, read_timeout=15, retries={"total_max_attempts": 2}))
    install(sys.argv[1], sys.argv[2], client,
            Path("/etc/dukaansaathi/release-bucket").read_text().strip())
