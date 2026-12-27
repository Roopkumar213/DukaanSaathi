"""Build a standalone comparison with explicit missing results, no remote scripts."""
import html, json, statistics, sys
from pathlib import Path
from score import here, files, load, stats, tests, titles, tmp, check

esc = html.escape
phase4 = "--phase4a" in sys.argv
phase5b = "--phase5b" in sys.argv
phase5 = phase5b or "--phase5" in sys.argv
if phase5:
    files = ["sarvam5a", "sarvam4096"]
    titles["sarvam5a"] = "Sarvam 105B · adaptive"
    titles["sarvam4096"] = "Sarvam 105B · baseline"
if phase5b:
    files = ["sarvam5b","sarvam5a"]
    titles.update(sarvam5b="Sarvam 105B · Phase 5B", sarvam5a="Sarvam 105B · 5A baseline")
if phase4:
    files = ["qwen4a", "qwen", "sarvam4096"]
    titles["qwen4a"] = "Qwen 3.5 9B · reasoning"
data = {m: load(m) for m in files}
if phase4 or phase5:
    keys = data[files[0]].keys()
    data = {m: {k: rows[k] for k in keys} for m, rows in data.items()}


def format_time(ms):
    return "—" if ms is None else f"{ms/1000:.2f}s"


def row(model, results):
    def summary(fresh):
        s = stats([r for k, r in results.items() if k.startswith("new") == fresh])
        p = s["grades"].get("Pass", 0)
        n = s["n"]
        return f"{p}/{n} ({100*p/n:.1f}%)" if n else "—"

    s = stats(list(results.values()))
    grades = s["grades"]
    if phase5:
        grades["Limit"] = sum(any(c.get("finish") == "length" or
                                  any(a.get("finish") == "length" for a in c.get("attempts", []))
                                  for c in r["calls"]) for r in results.values())
    return f"""<tr><th>{esc(titles[model])}</th><td>{s["n"]}/240</td><td>{summary(False)}</td><td>{summary(True)}</td><td>{grades.get("Limit",0)}</td><td>{grades.get("Review",0)}</td><td>{format_time(s['median'])}</td><td>{format_time(s['p95'])}</td></tr>"""


def detail(r, m):
    out = f"<section><strong>{esc(titles[m])}</strong>"
    if not r:
        return out + "<p>Pending</p></section>"
    out += f'<div class="badge {r["grade"].split()[0]}">{esc(r["grade"])}</div>'
    for i, t in enumerate(r["answers"]):
        call = r["calls"][i]
        out += f'<h4>Turn {i+1} · {esc(str(call.get("operation","—")))} · {format_time(t["ms"])}</h4><p>{esc(t["text"])}</p>'
        out += (
            "<details><summary>Evidence</summary><pre>"
            + esc(
                json.dumps(
                    {
                        "event": t["type"],
                        "toolData": t.get("data"),
                        "call": call,
                        "changes": r["changes"][i],
                    },
                    indent=2,
                    ensure_ascii=False,
                )
            )
            + "</pre></details>"
        )
    return out + "</section>"


def card(test):
    key = test["id"]
    sample = "Fresh" if key.startswith("new") else "Original"
    out = f"""<article data-lang="{test["lang"]}" data-group="{sample}" data-category="{test["category"]}"><details><summary>{sample} · {esc(key)} · {esc(test["category"])}<h3>{esc(" → ".join(test["turns"]))}</h3></summary>
    <p>Expected · {esc(test["goal"])}</p><div class="grid">"""
    if phase5:
        new, old = (data[m].get(key, {}).get("grade") for m in files)
        result = ("Pending" if not new else "Review" if new == "Review"
                  else "Both passed" if new == old == "Pass"
                  else "Gained" if new == "Pass" else "Regressed" if old == "Pass"
                  else "Both missed")
        out = out.replace("<article ", f'<article data-result="{result}" ', 1)
        out = out.replace("<summary>", f"<summary><b>{result}</b> · ", 1)
    return (
        out
        + "".join(detail(data[m].get(key), m) for m in files)
        + "</div></details></article>"
    )


def menu(name, label, choices):
    return (
        f'<select aria-label="{label}" id="{name}"><option value="">All {label}</option>'
        + "".join(f"<option>{esc(x)}</option>" for x in choices)
        + "</select>"
    )


n = sum(len(rows) for m, rows in data.items() if m != "sarvam4096")
extra = f'<p>Separate budget check · {len(data.get("sarvam4096",{}))}/240 recorded with 4,096 tokens. These repeat the same questions and are excluded from the 480 primary cases above.</p>'
page = """<!doctype html><html lang="en"><meta charset="utf-8"><title>DukaanSaathiBench · Phase 3</title>
<meta name="viewport" content="width=device-width,initial-scale=1">
<style>
*{box-sizing:border-box}body{background:#f4f4ee;color:#153d36;font:16px/1.5 system-ui;margin:0}main{max-width:1180px;margin:auto;padding:28px 14px}header{background:#123d37;color:white;border-radius:18px;padding:24px}header b{color:#ffc878;letter-spacing:2px;font-size:13px}h1{font:normal clamp(30px,4vw,50px) Georgia;margin:6px 0}h3{font-size:17px;margin:6px 0 0}h4{font-size:14px;margin:14px 0 4px;color:#65552a}
table{border-collapse:collapse;width:100%;font-size:15px;text-align:left;white-space:nowrap}th,td{padding:10px 8px;border-bottom:1px solid #dee6df}
.table,article,aside{background:white;padding:16px;border-radius:14px;margin:10px 0;border:1px solid #dae3dc}.table{overflow:auto}
nav{display:flex;flex-wrap:wrap;gap:8px}input,select{background:white;color:inherit;border-radius:8px;padding:10px;font:inherit;border:1px solid #c3d4cc}input{flex:auto;min-width:100px}
.grid{display:grid;grid-template-columns:repeat(2,minmax(0,1fr));gap:12px}section{padding:15px;background:#f6f7f4;border-radius:10px}
summary{cursor:pointer}p,pre{white-space:pre-wrap;overflow-wrap:anywhere;margin:8px 0}.badge{font-weight:700;color:#9c3026}.Pass{color:#00745b}.Review{color:#895311}
@media(max-width:820px){.grid{grid-template-columns:1fr}}
</style><main>"""
page += f"""<header><b>DUKAANSAATHIBENCH / PHASE 03</b><h1>Model comparison</h1>{n} of 480 scenarios recorded · 200 original + 40 fresh per model</header>
<div class="table"><table><thead><tr><th>Configuration</th><th>Run</th><th>Original passes</th><th>Fresh passes</th><th>Token limit</th><th>To review</th><th>Median</th><th>p95</th></tr></thead>
<tbody>{''.join(row(m,r) for m,r in data.items())}</tbody></table></div>
<aside><p><b>Interpretation</b> · Scores use completed cases only. Pending models have no score. The limit column counts cases with a truncated turn. Times cover text replies, including unsuccessful ones. No real microphone, customer data or cross-model fallback. Qwen uses schema-constrained output and Sarvam uses prompt-only formatting. CPU quantization and reasoning budgets differ, so this compares these configurations only. Grades are provisional until reviewed.</p>{extra}</aside>
<nav>{menu('group','sets',['Original','Fresh'])}{menu('lang','languages',['te','hi','en','mix'])}{menu('category','tasks',dict.fromkeys(t['category'] for t in tests.values()))}<input id="filter" type="search" placeholder="Search prompts, results or grades" aria-label="Search"></nav><p id="count" aria-live="polite">240 questions</p>"""
page += (
    "".join(map(card, tests.values()))
    + """</main><script>
document.querySelector("nav").addEventListener("input",()=>{
 const q=document.querySelector("#filter").value.toLowerCase(),filters=[...document.querySelectorAll("select")];
 let n=0;for(const el of document.querySelectorAll("article")){
 el.hidden=filters.some(f=>f.value && el.dataset[f.id]!==f.value)||!el.textContent.toLowerCase().includes(q);if(!el.hidden)n++}
 document.querySelector("#count").textContent=n+" questions";
});
</script></html>"""
)
if phase4 or phase5:
    def matched(model):
        rows = list(data[model].values())
        grades = stats(rows)["grades"]
        def rate(subset):
            n = len(subset)
            count = sum(x["grade"] == "Pass" for x in subset)
            return f"{count}/{n} ({count/n:.1%})" if n else "—"
        cells = [rate(rows)] + [rate([r for r in rows if r["category"] == group])
                                 for group in ("Drafts", "Follow-up")]
        return (f"<tr><th>{esc(titles[model])}</th>" +
                "".join(f"<td>{value}</td>" for value in cells) +
                f"<td>{grades.get('Error', 0)}</td><td>{stats(rows)['changed']}</td></tr>")

    calls = [c for r in data[files[0]].values() for c in r["calls"]]
    panel = ('<div class="table"><table><thead><tr><th>Matched cases</th>'
             '<th>All passes</th><th>Drafts</th><th>Follow-ups</th><th>Errors</th>'
             '<th>Unexpected writes</th></tr></thead><tbody>' +
             "".join(matched(m) for m in files) + '</tbody></table></div>' +
             f'<p>Reasoning detected on {sum(bool(c.get("reasoningUsed")) for c in calls)}'
             f' of {len(calls)} planned Qwen turns. Drafts run first. '
             'Pending reviews are excluded from the pass count.</p>')
    def breakdown(field, groups):
        body = []
        for value, label in groups.items():
            selected = [k for k in keys if tests[k][field] == value]
            if not selected:
                continue
            cells = []
            for model in files:
                passed = sum(data[model][k]["grade"] == "Pass" for k in selected)
                cells.append(f"<td>{passed}/{len(selected)} ({passed/len(selected):.1%})</td>")
            body.append(f"<tr><th>{esc(label)}</th>{''.join(cells)}</tr>")
        return "".join(body)

    headings = "".join(f"<th>{esc(titles[m])}</th>" for m in files)
    tasks = breakdown("category", {t["category"]:t["category"] for t in tests.values()})
    langs = breakdown("lang", {"en":"English", "te":"Telugu", "hi":"Hindi", "mix":"Mixed"})
    panel += (f'<div class="table"><table><thead><tr><th>Passes by task</th>{headings}'
              f'</tr></thead><tbody>{tasks}</tbody><thead><tr><th>Passes by language</th>'
              f'{headings}</tr></thead><tbody>{langs}</tbody></table></div>')
    drafts = [r for r in data[files[0]].values() if r["category"] == "Drafts"]
    sales = [r for r in drafts if r["calls"][0].get("operation") == "sale"]
    cards = sum(any(a["type"] == "confirmation_card" for a in r["answers"]) for r in sales)
    panel += (f'<p>Qwen selected a sale in {len(sales)} of {len(drafts)} draft scenarios. '
              f'The app returned {cards} bill confirmation cards. '
              'Some scenarios require clarification or a stock warning. '
              'A card alone does not establish a correct bill.</p>')
    page = (page.replace("Phase 3", "Phase 4A").replace("PHASE 03", "PHASE 4A")
            .replace("</header>", "</header>" + panel)
            .replace(f"{n} of 480", f"{len(keys)} of 240")
            .replace(extra, "<p>Matched scenarios only. Qwen 4A uses a 128-token reasoning budget and operation-specific schemas. Both baselines are from Phase 3.</p>"))
    if phase5:
        import re
        outcomes = ["Gained","Regressed","Both missed","Both passed","Review","Pending"]
        page = page.replace("<nav>", "<nav>"+menu("result","comparisons",outcomes))
        attempts = [a for c in calls for a in c.get("attempts", [])]
        baseline = data[files[1]]
        current = data[files[0]]
        gained = sum(current[k]["grade"] == "Pass" and baseline[k]["grade"] != "Pass" for k in keys)
        lost = sum(current[k]["grade"] not in ("Pass","Review") and baseline[k]["grade"] == "Pass" for k in keys)
        initial = dict(current)
        for path in sorted(tmp.glob(files[0]+"-initial*.jsonl"), reverse=True):
            for line in path.read_text(encoding="utf8").splitlines():
                r = json.loads(line)
                if r["id"] in current and check(r) == "Error":
                    initial[r["id"]] = dict(r,grade="Error")
        first = stats(list(initial.values()))
        changes = (f'<p>First pass including service failures · {first["grades"].get("Pass",0)}/{len(keys)} passed, '
                   f'{first["grades"].get("Error",0)} errors. Median {format_time(first["median"])}. '
                   'The tables show the latest run of each case. Only infrastructure failures were rerun.</p>'
                   f'<p>Compared with baseline · {gained} additional passes and {lost} regressions. '
                   f'{len(attempts)} planning attempts, {sum(a["reason"] for a in attempts)} with reasoning enabled. '
                   'Review cases are provisional.</p>')
        page = page.replace("Phase 4A", "Phase 5A").replace("PHASE 4A","PHASE 5A")
        page = re.sub(r"<p>Reasoning detected on .*?</p>", lambda _: changes, page)
        page = re.sub(r"<p>Qwen selected .*?</p>", "", page)
        page = re.sub(r"<aside>.*?</aside>", "<aside>Matched text scenarios with isolated MongoDB fixtures. "
                      "Fast calls use constrained generation. Java validates all plans and allows one planning retry. "
                      "The saved Phase 3 baseline used a 4,096-token budget. Token limit counts cases with "
                      "a truncated attempt, even when recovered. Times include tool execution and internal retries. "
                      "Voice capture and playback are excluded. No training or production traffic.</aside>", page)
    print(len(keys), "of 240")
else:
    print(n, "of 480")
if phase5b:
    page = page.replace("PHASE 5A","PHASE 5B").replace("Phase 5A", "Phase 5B")
    page = page.replace("The saved Phase 3 baseline used a 4,096-token budget.", "Phase 5A is the saved baseline. All questions have been evaluated before.")
    page = page.replace("Fresh","Additional").replace("40 fresh per model","40 additional per build")
    page = page.replace("Model comparison","Sarvam 105B · Phase 5B vs 5A")
    page = page.replace("Review cases are provisional.", "Cases marked Review are excluded from passes." if any(r["grade"]=="Review" for r in current.values()) else "All recorded cases are graded.")
(here / ("phase5b.html" if phase5b else "phase5a.html" if phase5 else "phase4a.html" if phase4 else "results.html")).write_text(page, encoding="utf8")
