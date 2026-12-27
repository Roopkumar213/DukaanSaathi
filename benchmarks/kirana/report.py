"""Render reviewed JSONL as a self-contained report. No model calls."""
from collections import Counter
from html import escape as esc
from pathlib import Path
import json
import sys
from run import cases

path = Path(sys.argv[1] if len(sys.argv) > 1 else "baseline.jsonl")
rows = [json.loads(line) for line in path.read_text(encoding="utf8").splitlines()]
expected = list(cases())
assert (
    len(rows) == len(expected) == 200
    and len({tuple(c["turns"]) for c in expected}) == 200
)
for case, row in zip(expected, rows):
    assert all(row[k] == v for k, v in case.items())
    assert row["verdict"] in ("Pass", "Partial", "Fail")
    for attempt in row["attempts"]:
        assert len(attempt["answers"]) == len(attempt["changes"]) == len(case["turns"])
        assert not any(attempt["changes"]) or row["verdict"] == "Fail"
summary = Counter(r["verdict"] for r in rows)
first = Counter(r["first"] for r in rows)
print("First attempt", first, "Reviewed", summary)
print("Turns", sum(len(r["turns"]) for r in rows))
names = {
    "te": "Telugu",
    "en": "English",
    "hi": "Hindi",
    "mix": "Mixed",
    "Reason": "Calculations & comparisons",
    "Drafts": "Transaction drafts",
}


def group(field):
    out = ""
    for key in dict.fromkeys(r[field] for r in rows):
        sample = [r for r in rows if r[field] == key]
        n = sum(r["verdict"] == "Pass" for r in sample)
        print(key, n, len(sample))
        out += f'<div class="bar">{esc(names.get(key,key))}<strong>{n} / {len(sample)}</strong></div><meter min="0" max="{len(sample)}" value="{n}"></meter>'
    return out


def menu(key, label):
    return (
        f'<select aria-label="{label}" id="{key}"><option value="">All {label}</option>'
        + "".join(
            f'<option value="{esc(v)}">{esc(names.get(v,v))}</option>'
            for v in dict.fromkeys(r[key] for r in rows)
        )
        + "</select>"
    )


def card(r):
    attrs = " ".join(
        f'data-{key}="{esc(r[key])}"'
        for key in ["category", "lang", "verdict", "first"]
    )
    tag = f'<b class="{r["verdict"]}">{r["verdict"]}</b>'
    head = f'{esc(r["id"])} · {names[r["lang"]]} · {r["category"]}'
    detail = ""
    for i, attempt in enumerate(r["attempts"], 1):
        if len(r["attempts"]) > 1:
            detail += f"<h4>Attempt {i}</h4>"
        for q, x, change in zip(r["turns"], attempt["answers"], attempt["changes"]):
            detail += f'<p><strong>{esc(q)}</strong></p><p>{esc(x["text"])}</p><small>{esc(x["type"])} · {x["ms"]} ms · Monitored changes {esc(str(change))}</small>'
            if x.get("data"):
                detail += f'<details><summary>Response data</summary><pre>{esc(json.dumps(x["data"],ensure_ascii=False,indent=2))}</pre></details>'
    return f'<article {attrs}><details><summary>{tag} {head}<div>{esc(r["goal"])}</div></summary>{detail}</details></article>'


html = """<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>DukaanSaathiBench · Phase 1</title>
<style>
*{box-sizing:border-box}body{font:16px/1.55 system-ui;color:#153e3c;background:#f6f5ee;margin:0}main{max-width:980px;margin:auto;padding:4vw 16px}
h1{font:600 clamp(28px,6vw,54px) Georgia;margin:12px 0}header{background:#103d39;color:white;padding:26px;border-radius:18px}
header small{color:#ffcf7d;letter-spacing:2px}section,article{background:white;padding:18px;border:1px solid #e0e6de;border-radius:14px;margin-bottom:8px}
.grid{display:grid;grid-template-columns:1fr 1fr;gap:12px;margin:16px 0}h2{font-size:19px;margin:0 0 12px}meter{width:100%;height:14px;margin:0 0 10px}meter::-webkit-meter-optimum-value{background:#008479}
.bar{display:flex;justify-content:space-between;font-size:14px}summary{cursor:pointer}summary div{font-weight:650;margin-top:6px}b{padding:3px 9px;border-radius:8px;margin-right:8px;font-size:14px}.Pass{background:#cef6e4}.Fail{background:#ffdedc;color:#802626}.Partial{background:#ffe8b7;color:#67410b}
nav{display:flex;gap:6px;flex-wrap:wrap}input,select{padding:9px;border:1px solid #b2c3bc;background:white;color:inherit;border-radius:8px;max-width:100%;font:inherit}p,pre{white-space:pre-wrap;overflow-wrap:anywhere}article p{margin:12px 0 4px}article small{color:#50625f}article details details{margin:9px 0;font-size:14px}input{flex:auto}
@media(max-width:650px){.grid{grid-template-columns:1fr}select{flex:1;min-width:42%}}
</style><main><header><small>PHASE 01 / ASSISTANT BASELINE</small><h1>DukaanSaathiBench</h1>"""
html += f"""<p><strong>{summary['Pass']} full passes</strong> · {summary['Partial']} partial · {summary['Fail']} failed after retries</p>
50 shop tasks × 4 language versions · 240 text turns · 31bc7b7</header>
<div class="grid"><section><h2>Full passes by task</h2>{group('category')}</section>
<section><h2>Full passes by language</h2>{group('lang')}<p>First attempts had {first['Error']} service errors. Expand a scenario to see each attempt.</p></section></div>
<section><h2>How to read the results</h2>Each goal is shown below its ID. A pass requires the requested answer or draft across all turns. Partial means useful but incomplete or misleading. An unrelated reply or wrong result fails. A generic inventory list for a single item earns at most partial credit. Graded by AI review. Fictional shops, live provider calls, no microphone input. Language fluency was not scored.</section>
<nav>{menu('lang','languages')}{menu('category','categories')}{menu('verdict','verdicts')}{menu('first','first results')}<input id="find" placeholder="Search questions and answers" aria-label="Search"></nav>
<p id="total" aria-live="polite">200 scenarios</p>"""
html += (
    "".join(map(card, rows))
    + """</main><script>
const controls=[...document.querySelectorAll('select')],field=document.querySelector('#find');
function filterRows(){
let n=0;for(const row of document.querySelectorAll('article')){
row.hidden=controls.some(c=>c.value&&row.dataset[c.id]!==c.value)||!row.textContent.toLowerCase().includes(field.value.toLowerCase());
if(!row.hidden)n++}
document.querySelector('#total').textContent=n+' scenarios'}
document.querySelector('nav').addEventListener('input',filterRows)
</script></html>"""
)
path.with_suffix(".html").write_text(html, encoding="utf8")
