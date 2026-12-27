"""Phase 5C paired replay. Generated speech, never label this field audio.
Noise: DEMAND, Thiemann, Ito & Vincent, CC BY-SA 3.0, https://zenodo.org/records/1227121
Use the first 8000001 bytes of PCAFETER_16k.zip. Derived mixed recordings stay in memory.
"""
from pathlib import Path
import base64, io, json, os, re, struct, sys, time, urllib.request as http, wave, zlib
import numpy as np
from trial import run, scrub
from holdout import cases
import score

phase5h = "--phase5h" in sys.argv
phase5g = phase5h or '--phase5g' in sys.argv
phase5f = '--phase5f' in sys.argv or phase5g
phase5e = '--phase5e' in sys.argv or phase5f
phase5d = '--phase5d' in sys.argv
tmp = score.tmp
tests = cases(score.tests)
selected = [r for k,r in tests.items() if k[:3] in ('C01','C02','C04','C12')]
cache = tmp/'phase5c-voice'
cache.mkdir(exist_ok=True)

def samples(data):
    with wave.open(io.BytesIO(data)) as w:
        assert (w.getnchannels(),w.getframerate(),w.getsampwidth()) == (1,16000,2)
        return np.frombuffer(w.readframes(w.getnframes()),dtype='<i2').astype(float)

def noise():
    data=(tmp/'p5caf-sample.zip').read_bytes()
    i=data.index(b'PK\x03\x04',4)
    crc,size,raw,n,e=struct.unpack_from('<IIIHH',data,i+14)
    start=i+30+n+e
    wav=zlib.decompress(data[start:start+size],-15)
    assert len(wav)==raw and zlib.crc32(wav)==crc
    return samples(wav)

def synth():
    key=re.findall(r"(?m)^SARVAM_API_KEY=(.+)",(tmp.parent/'.env').read_text(encoding='utf-8-sig'))[-1].strip().strip(chr(34)+chr(39))
    for r in selected:
        path=cache/(r['id']+'.wav')
        if path.exists(): continue
        lang=r['lang']
        if lang=='mix': lang='te' if 'లో' in r['turns'][0] or 'ఎన్ని' in r['turns'][0] else 'hi'
        payload=dict(text=r['turns'][0],target_language_code=lang+'-IN',model='bulbul:v3',speaker='shubh',speech_sample_rate=16000,output_audio_codec='wav')
        req=http.Request('https://api.sarvam.ai/text-to-speech',json.dumps(payload).encode(),{'api-subscription-key':key,'Content-Type':'application/json'})
        with http.urlopen(req,timeout=40) as res:
            data=base64.b64decode(json.load(res)['audios'][0])
        print(r['id'],len(samples(data))/16000,flush=True)
        path.write_bytes(data)

def mix(s,n,snr):
    if snr is not None:
        s=s+n*(np.linalg.norm(s)/np.linalg.norm(n))*10**(-snr/20)
    return np.rint(s*(29000/np.max(abs(s)))).astype('<i2').tobytes()

if __name__=='__main__':
    print(len(noise()))
    if phase5d or phase5e:
        assert all((cache/(r['id']+'.wav')).exists() for r in selected)
    else: synth()

def replay(job):
    i,r,snr,bg = job
    lang=r['lang'] if r['lang']!='mix' else 'en'
    result=dict(id=r['id'],snr=snr,source=r['turns'][0],partial=0,heard='',reply='',audio=False)
    s=samples((cache/(r['id']+'.wav')).read_bytes())
    start=i*9*16000
    pcm=mix(s,bg[start:start+len(s)],snr)
    time.sleep(1.6)
    shop,token=run.seed()
    before=run.snapshot(shop)
    try:
        with run.connect('ws://127.0.0.1:18936/ws/voice-assistant?token='+token,proxy=None,ping_interval=None) as ws:
            ready=json.loads(ws.recv(timeout=20))
            assert ready['model']=='sarvam-105b'
            for j in range(0,len(pcm),3200):
                block=pcm[j:j+3200]
                ws.send(json.dumps(dict(type='audio',language=lang,turn=1,data=base64.b64encode(block).decode())))
                time.sleep(len(block)/32000)
            t=time.monotonic()
            ws.send(json.dumps(dict(type='audio_end',language=lang,turn=1)))
            while True:
                a=json.loads(ws.recv(timeout=85))
                ms=round((time.monotonic()-t)*1000)
                kind=a['type']
                if kind=='transcript_partial': result['partial']+=1
                elif kind=='transcript': result.update(heard=a['text'],asr_ms=ms,recognizer=a.get('recognizer'))
                elif kind=='audio_out':
                    result.update(audio=bool(a.get('data')),audio_ms=ms)
                    break
                elif kind=='state' and result['reply']: break
                elif kind!='state':
                    result['review']=a.get('reviewSpeech',False);result.update(reply=a.get('spokenReply') or a.get('message',''),kind=kind,reply_ms=ms)
                    if kind=='error': break
    except Exception as exc:
        result['error']=type(exc).__name__
    after=run.snapshot(shop)
    result['changes']=[k for k in before if before[k]!=after[k]]
    return result

def bench():
    from concurrent.futures import ThreadPoolExecutor
    import subprocess
    out=tmp/('voice5e.jsonl' if phase5e else 'voice5d.jsonl' if phase5d else 'voice5c.jsonl')
    if '--repeat' in sys.argv:
        assert phase5e
        out=tmp/'voice5e-repeat.jsonl'
    if phase5f: out=out.with_name(out.name.replace('voice5e','voice5f'))
    if '--refined' in sys.argv:
        assert phase5f
        out=out.with_name(out.name.replace('voice5f','refined5f'))
    if phase5g: out=out.with_name(out.name.replace('voice5f','forced5g' if '--force-local' in sys.argv else 'voice5g'))
    if '--final-g' in sys.argv and '--force-local' not in sys.argv: out=out.with_name(out.name.replace('voice5g','final5g'))
    if '--review-test' in sys.argv: out=tmp/'review5g.jsonl'
    if phase5h: out=out.with_name(out.name.replace("5g","5h"))
    done={(x['id'],x['snr']) for x in map(json.loads,out.read_text(encoding='utf8').splitlines())} if out.exists() else set()
    bg=noise()
    jobs=[(i,r,v,bg) for i,r in enumerate(selected) for v in ([None,5] if i%2==0 else [5,None]) if (r['id'],v) not in done]
    if not jobs: return
    key=re.findall(r"(?m)^SARVAM_API_KEY=(.+)",(tmp.parent/'.env').read_text(encoding='utf-8-sig'))[-1].strip().strip(chr(34)+chr(39))
    env={k:v for k,v in os.environ.items() if not any(x in k.upper() for x in ("KEY","SECRET","PASSWORD","TOKEN","MONGODB"))}
    env.update(SARVAM_API_KEY=key,KIRANA_PHASE5='1',KIRANA_SERVER_SECONDS='1800')
    if phase5g: env.update(LOCAL_ASR_ENABLED='true',KIRANA_FORCE_LOCAL=str(int('--force-local' in sys.argv)))
    app=subprocess.Popen([sys.executable,run.BASE/'start.py',next((tmp/'mongo').rglob('mongod.exe')),next((tmp/('p5h/target' if phase5h else 'p5greview/target' if '--final-g' in sys.argv else 'p5grelease/target' if phase5g else 'p5fvoice/target' if '--refined' in sys.argv else 'p5frelease/target' if phase5f else 'p5erelease/target' if phase5e else 'p5dverified/target' if phase5d else 'p5brelease/target')).glob('*.jar'))],stdout=subprocess.PIPE,text=True,env=env)
    work=Path(app.stdout.readline().strip())
    try:
        assert app.stdout.readline().strip()=='ready'
        with out.open('a',encoding='utf8') as f,ThreadPoolExecutor(1 if "--force-local" in sys.argv else 2) as pool:
            for j in range(0,len(jobs),4):
                for row in pool.map(replay,jobs[j:j+4]):
                    print(json.dumps(row,ensure_ascii=False),file=f,flush=True)
                    print(row['id'],row['snr'],row.get('kind'),row.get('error'),flush=True)
                    if row['changes']: raise RuntimeError('unexpected write')
    finally:
        if work.name.startswith('kirana-') and work.exists(): (work/'stop').touch()
        app.wait(timeout=60)

if __name__=='__main__' and '--replay' in sys.argv:
    bench()
