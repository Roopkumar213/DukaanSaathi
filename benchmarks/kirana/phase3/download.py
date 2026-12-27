import concurrent.futures, urllib.request as u, pathlib, hashlib, time, os, sys

folder = pathlib.Path(os.environ["LOCALAPPDATA"]) / "DukaanSaathiBench"
folder.mkdir(exist_ok=True)
for name, model, size, sha in [
    (
        "Qwen3.5-9B",
        "Qwen3.5-9B-Q4_K_M",
        5680522464,
        "03b74727a860a56338e042c4420bb3f04b2fec5734175f4cb9fa853daf52b7e8",
    ),
]:
    path = folder / (model + ".gguf")
    if path.exists():
        continue
    part = path.with_suffix(".part")
    url = f"https://huggingface.co/unsloth/{name}-GGUF/resolve/main/{path.name}"
    block = 16 * 1024**2
    idx = path.with_suffix(".done")
    done = set(idx.read_text().split()) if idx.exists() else set()
    if not part.exists():
        with part.open("wb") as w:
            w.truncate(size)

    def fetch(i):
        if str(i) in done:
            return
        lo = i * block
        hi = min(size, lo + block) - 1
        for t in range(5):
            try:
                with u.urlopen(
                    u.Request(url, headers={"Range": f"bytes={lo}-{hi}"}), timeout=90
                ) as r:
                    assert r.status == 206 and r.headers["Content-Range"].startswith(
                        f"bytes {lo}-{hi}/"
                    )
                    data = r.read()
                    assert len(data) == hi - lo + 1
                with part.open("r+b") as w:
                    w.seek(lo)
                    w.write(data)
                with idx.open("a") as w:
                    w.write(str(i) + "\n")
                return
            except Exception as e:
                print("retry", i, type(e).__name__, getattr(e, "code", ""), flush=True)
                if t == 4:
                    raise
                time.sleep(2 + t * 2)

    start = time.time()
    with concurrent.futures.ThreadPoolExecutor(6) as pool:
        for k, _ in enumerate(pool.map(fetch, range((size + block - 1) // block))):
            if k % 10 == 0:
                print(name, k, round(time.time() - start, 2), flush=True)
    h = hashlib.sha256()
    with part.open("rb") as f:
        while b := f.read(block):
            h.update(b)
    if h.hexdigest() != sha:
        idx.write_text("")
        raise ValueError("File digest did not match")
    part.rename(path)
    print("verified", model, flush=True)
