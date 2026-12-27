"""Render a paired, offline comparison of two reviewed DukaanSaathiBench runs."""
from pathlib import Path
from html import escape
from collections import Counter
from statistics import median
import json, math
from run import cases

root = Path(__file__).parent


def read(name):
    rows = [
        json.loads(x) for x in (root / name).read_text(encoding="utf8").splitlines()
    ]
    assert len(rows) == 200
    for c, r in zip(cases(), rows):
        assert all(r[k] == v for k, v in c.items())
        for att in r["attempts"]:
            assert len(att["changes"]) == len(att["answers"]) == len(c["turns"])
            assert not any(att["changes"]) or r["verdict"] == "Fail"
    return rows


old, new = read("baseline.jsonl"), read("phase2.jsonl")
rank = {"Pass": 2, "Partial": 1, "Fail": 0}


def outcome(a, b):
    if a["verdict"] == b["verdict"]:
        return "Unchanged"
    return "Improved" if rank[b["verdict"]] > rank[a["verdict"]] else "Regressed"


pairs = list(zip(old, new))
print(Counter(outcome(a, b) for a, b in pairs))
print(Counter((a["verdict"], b["verdict"]) for a, b in pairs))


def total(rows):
    return sum(r["verdict"] == "Pass" for r in rows)


def speed(rows):
    times = sorted(
        t["ms"]
        for r in rows
        for t in r["attempts"][0]["answers"]
        if t["type"] != "error"
    )
    return median(times), times[math.ceil(len(times) * 0.95) - 1]


def panel(field):
    out = ""
    for k in dict.fromkeys(r[field] for r in old):
        aa, bb = ([r for r in rows if r[field] == k] for rows in (old, new))
        x, y = total(aa), total(bb)
        print(k, x, y, len(aa))
        label = {
            "te": "Telugu",
            "en": "English",
            "hi": "Hindi",
            "mix": "Mixed",
            "Reason": "Calculations & comparisons",
            "Drafts": "Transaction drafts",
        }.get(k, k)
        out += f'<div class="line"><span>{escape(label)}</span><b>{x} → {y} / {len(aa)}</b></div><div class="track"><div class="old" style="width:{100*x/len(aa)}%"></div><div class="new" style="width:{100*y/len(aa)}%"></div></div>'
    return out


def body(r, title):
    verdict = r["verdict"]
    out = f'<section><strong>{title}</strong> · <b class="{verdict}">{verdict}</b>'
    for i, att in enumerate(r["attempts"], 1):
        if len(r["attempts"]) > 1:
            out += f"<h4>Attempt {i}</h4>"
        for question, answer in zip(r["turns"], att["answers"]):
            out += f'<h4>{escape(question)}</h4><p>{escape(answer["text"])}</p><small>{escape(answer["type"])} · {answer["ms"]} ms</small>'
            if answer.get("data"):
                out += (
                    "<details><summary>Tool data</summary><pre>"
                    + escape(json.dumps(answer["data"], ensure_ascii=False, indent=2))
                    + "</pre></details>"
                )
    return out + "</section>"


def card(a, b):
    change = outcome(a, b)
    return f"""<article data-result="{change}" data-category="{b['category']}" data-lang="{b['lang']}" data-verdict="{b['verdict']}"><details>
    <summary><b class="{change}">{change}</b> · {b['id']} · {b['category']} · {a['verdict']} → {b['verdict']}
    <div>{escape(b['goal'])}</div></summary><div class="pair">{body(a,'Phase 1')}{body(b,'Phase 2')}</div></details></article>"""


def menu(key, title, keys):
    return (
        f'<select id="{key}" aria-label="{title}"><option value="">All {title}</option>'
        + "".join(f"<option>{escape(v)}</option>" for v in dict.fromkeys(keys))
        + "</select>"
    )


print("Latency", speed(old), speed(new))
print(
    "Verdicts",
    Counter(r["verdict"] for r in new),
    "First",
    Counter(r["first"] for r in new),
)
html = """<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>DukaanSaathiBench · Phase 2</title><style>
*{box-sizing:border-box}body{font:16px/1.5 system-ui;color:#133f3a;background:#f6f5ee;margin:0}main{max-width:1050px;margin:auto;padding:30px 12px}
header{background:#123e38;color:white;padding:28px;border-radius:20px}header strong{color:#ffcc75;letter-spacing:2px;font-size:13px}h1{font:600 clamp(28px,5vw,48px) Georgia;margin:12px 0}
section,article{background:white;padding:18px;border:1px solid #d5e1dc;border-radius:14px;margin-bottom:8px;min-width:0}
.pair{display:grid;grid-template-columns:1fr 1fr;gap:12px;margin:16px 0}h2{font-size:19px;margin:0 0 12px}.line{display:flex;justify-content:space-between;gap:10px;font-size:14px}.line b{white-space:nowrap}
.track{background:#edf1ef;border-radius:3px;margin:5px 0 11px;overflow:hidden}.old,.new{height:6px;background:#ac8851}.new{background:#00816f}
summary{cursor:pointer}summary div{font-weight:600;margin-top:6px}.Pass,.Improved{color:#007161}.Fail,.Regressed{color:#ab2929}.Partial{color:#85540b}
nav{display:flex;flex-wrap:wrap;gap:6px}input,select{padding:9px;border:1px solid #b2c3bc;background:white;color:inherit;border-radius:8px;max-width:100%;font:inherit}
input{flex:auto}p,pre,h4{white-space:pre-wrap;overflow-wrap:anywhere}article p{margin:8px 0}small{color:#50625f}article details details{font-size:14px}
@media(max-width:700px){.pair{grid-template-columns:1fr}select{flex:1;min-width:44%}}
</style><main>"""
html += f"""<header><strong>DUKAANSAATHIBENCH / PHASE 02</strong><h1>{total(old)/2:g}% → {total(new)/2:g}% full passes</h1>
{total(new)-total(old):+} passes across 200 paired scenarios · 240 text turns per run · no fine-tuning</header>
<section><h2>Reliability before retries</h2>
First-attempt full passes {sum(r['first']=='Pass' for r in old)} → {sum(r['first']=='Pass' for r in new)} out of 200.
Scenarios with service errors {sum(r['first']=='Error' for r in old)} → {sum(r['first']=='Error' for r in new)}.
<p>After service retries, Phase 2 had {total(new)} full passes, {sum(r['verdict']=='Partial' for r in new)} partial answers and {sum(r['verdict']=='Fail' for r in new)} failures.</p></section>
<div class="pair"><section><h2>Task completion</h2>{panel('category')}</section><section><h2>Language versions</h2>{panel('lang')}
<p>First response median {speed(old)[0]} → {speed(new)[0]} ms<br>95th percentile {speed(old)[1]} → {speed(new)[1]} ms</p>
<small>Gold shows Phase 1. Teal shows Phase 2. Bars count full passes only.</small></section></div>
<section><h2>How to read this test</h2>AI-reviewed fictional shop interactions. Each task has four language versions. Expand a card for the original prompts, responses and structured tool data. A partial answer ranks between a pass and a failure. Only service errors qualify for retries. Timing excludes errors, microphone input and speech synthesis. Concurrency and provider load differed. These are development scenarios, not an independent test of generalization.</section>
<nav>{menu('result','changes',['Regressed','Improved','Unchanged'])}{menu('lang','languages',[r['lang'] for r in new])}{menu('category','tasks',[r['category'] for r in new])}{menu('verdict','phase 2 grades',rank)}<input type="search" id="search" placeholder="Search both runs" aria-label="Search both runs"></nav>
<p id="count" aria-live="polite">200 scenarios</p>"""
html += (
    "".join(card(a, b) for a, b in pairs)
    + """</main><script>
document.querySelector('nav').addEventListener('input',()=>{
const filters=[...document.querySelectorAll('select')], text=document.querySelector('#search').value.toLowerCase();
let n=0;for(const row of document.querySelectorAll('article')){
 row.hidden=filters.some(f=>f.value&&row.dataset[f.id]!==f.value)||!row.textContent.toLowerCase().includes(text);
 if(!row.hidden)n++;
}document.querySelector('#count').textContent=n+' scenarios';
});
</script></html>"""
)
(root / "comparison.html").write_text(html, encoding="utf8")
