from free_pilot import cases,models,folder,score,here,json
from collections import Counter
rows=[]
for i,m in enumerate(models):
    results={f.stem[2:]:json.loads(f.read_text(encoding='utf8')) for f in folder.glob(f'{i}-*.json')}
    assert all(r['model']==m and r['id']==k for k,r in results.items())
    rows.append(results)
rows.extend([score.load('sarvam'),score.load('sarvam4096')])
names=['GLM 5.3','Gemma 4 26B A4B','Nemotron Ultra','Sarvam 2,048','Sarvam 4,096']
def status(r):
    if not r: return 'Pending'
    call=r['calls'][0]
    return 'HTTP '+str(call['error']) if 'error' in call else r['grade']
lines=['# DukaanSaathi | Free endpoint pilot','',
'15 single-turn scenarios per model, 13 original and 2 from the fresh set. The same isolated test shop and scoring rules were used throughout. The Sarvam columns reuse earlier runs at two completion budgets. Only the three free endpoints were contacted for this pilot. No retries or paid alternatives were allowed.','',
'HTTP errors describe availability. They provide no evidence about whether a model could solve the task. Limit means generation stopped at the token cap. No plan means the app received no supported action.','',
'| Model | Results |','|---|---|']
for title,rs in zip(names,rows):
    counts=Counter(status(rs.get(k)) for k in cases)
    lines.append('| '+title+' | '+', '.join(f'{n} × {g}' for g,n in counts.items())+' |')
    print(title,counts)
lines+=['','| Case | Question | '+' | '.join(names)+' |','|---|---|---|---|---|---|---|']
for k in cases:
    lines.append('| '+' | '.join([k,score.tests[k]['turns'][0]]+[status(rs.get(k)) for rs in rows])+' |')
lines+=['','## Endpoint IDs','']+['- `'+m+'`' for m in models]
if all(set(rs)==set(cases) for rs in rows[:3]):
    assert len(list(folder.glob('*.sent')))==45
    (here/'free-pilot.md').write_text('\n'.join(lines)+'\n',encoding='utf8')
