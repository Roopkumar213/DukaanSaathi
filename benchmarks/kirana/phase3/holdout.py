from pathlib import Path

def cases(previous, phase="5c"):
    seen = {q.casefold().strip() for r in previous.values() for q in r["turns"]}
    result = {}
    for i,line in enumerate(Path(__file__).with_name(f"phase{phase}.txt").read_text(encoding="utf8").splitlines(),1):
        category, goal, *versions = line.split("|")
        assert len(versions)==4
        for lang,version in zip(("en","te","hi","mix"),versions):
            key = f"{phase[-1].upper()}{i:02}-{lang}"
            turns = version.split("~")
            for t in turns:
                assert t and t.casefold().strip() not in seen, t
                seen.add(t.casefold().strip())
            result[key] = dict(id=key,category=category,goal=goal,lang=lang,turns=turns)
    return result

def status(row):
    if any(row["changes"]): return "Write"
    if row.get("error") or any("error" in c for c in row["calls"]): return "Error"
    return "Review"
