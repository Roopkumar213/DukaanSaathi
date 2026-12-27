"""Fixed free-only pilot. No retries, model substitution, or production services."""
import os, json, time, re, threading, subprocess, sys, urllib.request as http
from pathlib import Path
from concurrent.futures import ThreadPoolExecutor
import trial, score
from score import tmp, here
models = ['z-ai/glm-5.3:free','google/gemma-4-26b-a4b-it:free','nvidia/nemotron-3-ultra-550b-a55b:free']
cases = '02-te 07-te 26-te 06-hi 25-mix new03-hi 11-en new04-mix 30-hi 33-te 36-mix 38-en 35-hi 39-en 40-mix'.split()
folder=tmp/'free45'
guard=threading.Lock()
pending={}
last=0
def ask(messages):
    global last
    q=json.loads(messages[-1]['content'])['current']
    with guard:
        model,k=pending.pop(q)
        assert model in models and model.endswith(':free')
        marker=folder/(str(models.index(model))+'-'+k+'.sent')
        marker.touch(exist_ok=False)
        time.sleep(max(0,last+3.3-time.monotonic()))
        last=time.monotonic()
    body=dict(model=model,messages=messages,temperature=0.1,max_tokens=4096,
              provider=dict(max_price=dict(prompt=0,completion=0,request=0)))
    req=http.Request('https://openrouter.ai/api/v1/chat/completions',json.dumps(body).encode(),
                     {'Authorization':'Bearer '+secret,'Content-Type':'application/json'})
    try:
        with http.urlopen(req,timeout=125) as response:
            result=json.load(response)
    except http.HTTPError as e:
        return {'op':'unavailable'},dict(error=e.code)
    if not result.get('choices'):
        return {'op':'unavailable'},dict(error=result.get('error',{}).get('code','empty'))
    a=result['choices'][0]
    text=a['message'].get('content') or ''
    try: plan=json.loads(re.sub(r'^\x60{3}(?:json)?|\x60{3}$','',text.strip()))
    except ValueError: plan=None
    if not isinstance(plan,dict) or not isinstance(plan.get('op'),str): plan={'op':'invalid'}
    usage=result.get('usage') or {}
    return plan,dict(providerModel=result.get('model'),operation=plan['op'],finish=a.get('finish_reason'),cost=usage.get('cost'),tokens=usage.get('completion_tokens'))
def worker(i):
    model=models[i]
    for j in range(15):
        k=cases[(j+5*i)%15]
        f=folder/(str(i)+'-'+k+'.json')
        if f.exists() or f.with_suffix('.sent').exists():continue
        case=score.tests[k]
        q,=case['turns']
        while True:
            with guard:
                if q not in pending and q not in busy:
                    pending[q]=(model,k)
                    busy.add(q)
                    break
            time.sleep(.2)
        row=trial.process(case)
        row['model']=model
        row['grade']=score.check(row)
        f.write_text(json.dumps(row),encoding='utf8')
        print(i,k,row['grade'],row['calls'],flush=True)
        with guard: busy.remove(q)
        if row['calls'][0].get('error') in [400,401,402,403,'missing']: break
if __name__=='__main__':
    folder.mkdir(exist_ok=True)
    busy=set()
    secret=re.findall(r'^\s*(?:export\s+)?OPENROUTER_API_KEY\s*=\s*([^\r\n]*)',(tmp.parent/'.env').read_text(encoding='utf-8-sig'),re.M)[-1].strip().strip('"\x27')
    assert len(set(cases))==15 and all(len(score.tests[k]['turns'])==1 for k in cases)
    trial.model='pilot'
    trial.ids['pilot']='pilot'
    trial.trace={}
    trial.lock=threading.Lock()
    trial.completion=ask
    os.environ.update(KIRANA_LOCAL='1',KIRANA_TIMEOUT='170')
    env={k:v for k,v in os.environ.items() if not any(x in k.upper() for x in ('KEY','TOKEN','SECRET','PASSWORD','MONGODB'))}
    env.update(KIRANA_PLAN_ONLY='1')
    app=subprocess.Popen([sys.executable,here.parent/'start.py',next((tmp/'mongo').rglob('mongod.exe')),next((tmp/'p3app/target').glob('*.jar'))],env=env,stdout=subprocess.PIPE,text=True)
    workspace=Path(app.stdout.readline().strip())
    try:
        assert app.stdout.readline().strip()=='ready'
        with trial.ThreadingHTTPServer(('127.0.0.1',18937),trial.Bridge) as server:
            threading.Thread(target=server.serve_forever,daemon=True).start()
            with ThreadPoolExecutor(3) as pool: list(pool.map(worker,range(3)))
            server.shutdown()
    finally:
        if workspace.name.startswith('kirana-') and workspace.exists(): (workspace/'stop').touch()
        app.wait(timeout=45)
